package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Receipt;
import canteen.api.WalletEntry;
import canteen.api.WalletState;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.TransactionRepo;
import canteen.desktop.data.TxRow;
import canteen.desktop.data.TxRow.Type;
import canteen.link.CardSession;
import canteen.link.WalletService;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sổ cái: giữ cho CSDL khớp với thẻ. Tiền thật nằm trên thẻ, CSDL ghi lại.
 * Lệch nhau thì tin thẻ (đã kiểm là thẻ thật), sửa sổ theo thẻ và để lại cảnh báo.
 */
public final class Ledger {

    /**
     * @param settled giao dịch treo từ lần trước, giờ đã biết kết quả
     * @param alerts  những chỗ thẻ và sổ lệch nhau; bình thường thì rỗng
     */
    public record Opened(WalletState wallet, List<WalletEntry> history, List<TxRow> settled, List<String> alerts) { }

    private final Database db;
    private final CardRepo cards;
    private final TransactionRepo transactions;
    private final AuditRepo audit;
    private final Outbox outbox;

    Ledger(Database db, CardRepo cards, TransactionRepo transactions, AuditRepo audit, Path folder) {
        this.db = db;
        this.cards = cards;
        this.transactions = transactions;
        this.audit = audit;
        outbox = new Outbox(folder);
    }

    // ---- Ghi biên nhận ----

    /** @return false nếu CSDL đang lỗi nên biên nhận phải cất tạm ra file */
    boolean confirm(long transactionId, Receipt r) {
        try {
            confirm(transactionId, r.balance(), r.counter(), r.nonce(), r.signature());
            return true;
        } catch (DataException e) {
            outbox.add(transactionId, r);
            return false;
        }
    }

    private void confirm(long id, int balance, int counter, byte[] nonce, byte[] signature) {
        db.transaction(() -> {
            TxRow tx = transactions.find(id).orElseThrow(() -> new DataException("Sổ không có giao dịch " + id));
            transactions.confirm(id, balance, counter, nonce, signature);
            if (counter >= cards.find(tx.cardId()).orElseThrow().lastCounter()) {
                cards.saveWallet(tx.cardId(), balance, counter);
            }
            if (tx.type() == Type.TRANSFER) {
                cards.clearOldBalance(tx.cardId());
            }
        });
    }

    /** Ghi nốt những biên nhận đang cất tạm. Ghi được hết rồi mới xóa file. */
    void flush() {
        List<Outbox.Item> waiting = outbox.items();
        if (!waiting.isEmpty()) {
            db.transaction(() -> waiting.forEach(i -> {
                if (transactions.find(i.transactionId()).isPresent()) {
                    confirm(i.transactionId(), i.balance(), i.counter(), i.nonce(), i.signature());
                } else {   // CSDL đã bị thay: để lại dấu vết chứ không kẹt mãi ở đây
                    audit.add(AuditRepo.Action.MISMATCH, null, "Có biên nhận của giao dịch " + i.transactionId()
                            + " nhưng sổ không có giao dịch đó");
                }
            }));
            outbox.clear();
        }
    }

    // ---- Đối soát ----

    /** So thẻ với sổ. Cần phiên PIN. Gọi trước mọi thao tác làm counter trên thẻ tăng. */
    Opened reconcile(CardSession session) throws CardOpException {
        flush();
        WalletService card = new WalletService(session);
        WalletState wallet = card.state();
        List<WalletEntry> history = card.history();
        long id = Long.parseUnsignedLong(session.status().cardId(), 16);
        CardRow row = cards.find(id).orElseThrow(() -> new DataException("Sổ không có thẻ " + id));
        if (wallet.counter() < row.lastCounter()) {
            String detail = "Counter trên thẻ là " + wallet.counter() + ", nhỏ hơn trong sổ là " + row.lastCounter();
            audit.add(AuditRepo.Action.MISMATCH, id, detail);
            throw new CardOpException(CardOpException.Kind.NOT_TRUSTED, detail
                    + ". Bộ nhớ thẻ có thể đã bị khôi phục về bản cũ. Giữ thẻ lại.");
        }
        List<TxRow> settled = new ArrayList<>();
        List<String> alerts = new ArrayList<>();
        db.transaction(() -> {
            settlePending(id, history, settled);
            copyUnknown(id, row.lastCounter(), history, alerts);
            compare(id, wallet, alerts);
            cards.saveWallet(id, wallet.balance(), wallet.counter());
            alerts.forEach(text -> audit.add(AuditRepo.Action.MISMATCH, id, text));
        });
        return new Opened(wallet, history, settled, alerts);
    }

    /** Lần trước mất kết nối giữa chừng: lịch sử trên thẻ cho biết giao dịch đã xảy ra hay chưa. */
    private void settlePending(long cardId, List<WalletEntry> history, List<TxRow> settled) {
        for (TxRow tx : transactions.pending(cardId)) {
            history.stream()
                    .filter(e -> e.counter() == tx.expectedCounter() && e.amount() == tx.amount()
                            && e.topUp() == tx.type().addsMoney())
                    .findFirst()
                    .ifPresentOrElse(e -> confirm(tx.id(), e.balance(), e.counter(), null, null),
                            () -> transactions.fail(tx.id()));
            settled.add(transactions.find(tx.id()).orElseThrow());
        }
    }

    private void copyUnknown(long cardId, int knownCounter, List<WalletEntry> history, List<String> alerts) {
        List<WalletEntry> oldestFirst = new ArrayList<>(history);
        Collections.reverse(oldestFirst);
        for (WalletEntry e : oldestFirst) {
            if (e.counter() > knownCounter && !transactions.knows(cardId, e.counter())) {
                transactions.recover(cardId, e);
                alerts.add("Thẻ có giao dịch số " + e.counter() + " (" + (e.topUp() ? "nạp " : "trả ")
                        + Money.text(e.amount()) + ") mà sổ chưa có. Đã chép vào sổ.");
            }
        }
    }

    private void compare(long cardId, WalletState wallet, List<String> alerts) {
        int booked = transactions.latest(cardId).map(TxRow::balance).orElse(0);
        if (booked != wallet.balance()) {
            alerts.add("Số dư trên thẻ là " + Money.text(wallet.balance()) + ", trong sổ là " + Money.text(booked));
        }
        int counter = Math.max(cards.find(cardId).orElseThrow().lastCounter(),
                transactions.latest(cardId).map(TxRow::counter).orElse(0));
        if (counter != wallet.counter()) {
            alerts.add("Counter nhảy từ " + counter + " lên " + wallet.counter()
                    + ": thẻ đã nhận lệnh có chữ ký của trường mà sổ không ghi");
        }
    }
}
