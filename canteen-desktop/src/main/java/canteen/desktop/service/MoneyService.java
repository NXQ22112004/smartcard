package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Receipt;
import canteen.api.WalletState;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.OrderRepo;
import canteen.desktop.data.OrderRepo.Line;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StaffRepo.Staff;
import canteen.desktop.data.TransactionRepo;
import canteen.desktop.data.TxRow;
import canteen.desktop.data.TxRow.Type;
import canteen.link.CardSession;
import canteen.link.WalletService;
import java.time.LocalDate;
import java.util.List;

/**
 * Nạp tiền, bán hàng, hạn mức. Trình tự chung: đối soát, ghi sổ PENDING, gửi lệnh xuống thẻ,
 * có biên nhận mới ghi CONFIRMED. Tắt máy hay rút thẻ ở bước nào thì lần đối soát sau cũng biết kết quả.
 */
public final class MoneyService {

    /** @param booked false: thẻ xong rồi nhưng CSDL lỗi, biên nhận đang cất tạm trong file */
    public record Done(long transactionId, Receipt receipt, boolean booked) { }

    private final Database db;
    private final Access access;
    private final CardRepo cards;
    private final TransactionRepo transactions;
    private final OrderRepo orders;
    private final Ledger ledger;
    private final SchoolKeys keys;

    MoneyService(Database db, Access access, CardRepo cards, TransactionRepo transactions, OrderRepo orders,
                 Ledger ledger, SchoolKeys keys) {
        this.db = db;
        this.access = access;
        this.cards = cards;
        this.transactions = transactions;
        this.orders = orders;
        this.ledger = ledger;
        this.keys = keys;
    }

    /** Đọc ví và đối soát, gọi ngay sau khi nhập PIN đúng. */
    public Ledger.Opened open(CardSession session) throws CardOpException {
        return ledger.reconcile(session);
    }

    public Done topUp(CardSession session, int amount) throws CardOpException {
        access.require(Role.ADMIN);
        return run(session, Type.TOPUP, amount, List.of());
    }

    /** Tiền ở thẻ cũ của chủ thẻ này, chưa chuyển sang thẻ đang cắm. */
    public int oldBalance(CardSession session) {
        return cards.oldBalance(id(session));
    }

    /** Chuyển hết số dư ở thẻ cũ sang thẻ đang cắm, bằng lệnh nạp có chữ ký của trường. */
    public Done transferOldBalance(CardSession session) throws CardOpException {
        access.require(Role.ADMIN);
        ledger.reconcile(session);   // lần chuyển trước có thể đã xong mà chưa kịp ghi sổ
        int amount = oldBalance(session);
        if (amount == 0) {
            throw new DataException("Không còn số dư nào ở thẻ cũ");
        }
        for (TxRow tx : transactions.pendingOnOldCards(id(session))) {
            access.audit().add(AuditRepo.Action.MISMATCH, tx.cardId(), "Chuyển số dư khi thẻ cũ còn giao dịch treo số "
                    + tx.id() + ": " + tx.type().label() + " " + Money.text(tx.amount()) + ". Kiểm lại với chủ thẻ.");
        }
        return run(session, Type.TRANSFER, amount, List.of());
    }

    public Done pay(CardSession session, List<Line> cart) throws CardOpException {
        access.require(Role.ADMIN, Role.CASHIER);
        if (cart.isEmpty()) {
            throw new IllegalArgumentException("Giỏ hàng đang trống");
        }
        return run(session, Type.PAY, cart.stream().mapToInt(Line::total).sum(), cart);
    }

    private Done run(CardSession session, Type type, int amount, List<Line> cart) throws CardOpException {
        if (amount <= 0 || amount > WalletState.MAX) {
            throw new IllegalArgumentException("Số tiền một lần phải từ 1.000 đ đến " + Money.text(WalletState.MAX));
        }
        Staff staff = access.current();
        LocalDate today = LocalDate.now();
        return session.exclusive(() -> {
            int counter = ledger.reconcile(session).wallet().counter();
            CardRow row = cards.find(id(session)).orElseThrow();
            if (type == Type.PAY && row.expiry().isBefore(today)) {
                throw new DataException("Thẻ đã hết hạn ngày " + row.expiry().format(ProfileForm.DATE)
                        + ". Phòng quản lý gia hạn rồi mới thanh toán được.");
            }
            long[] tx = new long[1];
            db.transaction(() -> {
                tx[0] = transactions.start(row.cardId(), type, amount, counter + 1, today, staff.id());
                if (type == Type.PAY) {
                    orders.add(tx[0], staff.id(), cart);
                }
            });
            Receipt receipt;
            try {
                receipt = send(session, row, type, amount, today, counter);
            } catch (CardOpException e) {
                if (e.sw() > 0) {
                    transactions.fail(tx[0]);   // thẻ nói rõ là từ chối
                }
                throw e;   // mất kết nối: để PENDING, lần cắm sau đối soát mới biết
            }
            return new Done(tx[0], receipt, ledger.confirm(tx[0], receipt));
        });
    }

    private Receipt send(CardSession session, CardRow row, Type type, int amount, LocalDate today, int counter)
            throws CardOpException {
        WalletService card = new WalletService(session);
        byte[] cardId = IssuanceService.cardIdBytes(row.cardId());
        return type == Type.PAY ? card.pay(cardId, row.publicKey(), amount, today)
                : card.topUp(cardId, row.publicKey(), amount, today, counter, keys.signer());
    }

    // ---- Hạn mức ----

    /** Chủ thẻ tự hạ. */
    public WalletState lowerLimit(CardSession session, int limit) throws CardOpException {
        WalletService card = new WalletService(session);
        card.lowerLimit(limit);
        return card.state();
    }

    /** Phòng quản lý đặt mức bất kỳ, có chữ ký của trường. */
    public WalletState setLimit(CardSession session, int limit) throws CardOpException {
        access.require(Role.ADMIN);
        return session.exclusive(() -> {
            int counter = ledger.reconcile(session).wallet().counter();
            WalletService card = new WalletService(session);
            card.setLimit(IssuanceService.cardIdBytes(id(session)), limit, counter, keys.signer());
            WalletState now = card.state();
            cards.saveCounter(id(session), now.counter());
            access.audit().add(AuditRepo.Action.SET_LIMIT, id(session), "Hạn mức mới " + Money.text(limit));
            return now;
        });
    }

    private static long id(CardSession session) {
        return Long.parseUnsignedLong(session.lastStatus().cardId(), 16);
    }
}
