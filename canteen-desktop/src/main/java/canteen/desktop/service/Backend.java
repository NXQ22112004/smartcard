package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.desktop.data.AppConfig;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.AuditRepo.Action;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.MenuRepo;
import canteen.desktop.data.MenuRepo.MenuItem;
import canteen.desktop.data.OrderRepo;
import canteen.desktop.data.ReportRepo;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StudentRepo;
import canteen.desktop.data.TransactionRepo;
import java.nio.file.Path;
import java.util.List;

/** CSDL, kho khóa và các dịch vụ dùng chúng, mở một lần lúc phần mềm khởi động. */
public final class Backend implements AutoCloseable {

    private final Database db;
    private final SchoolKeys keys;
    private final StudentRepo students;
    private final CardRepo cards;
    private final AuditRepo audit;
    private final MenuRepo menu;
    private final OrderRepo orders;
    private final Access access;
    private final Ledger ledger;
    private final MoneyService money;
    private final ReportService reports;
    private final IssuanceService issuance;
    private final CardAuthService auth;
    private final HolderService holders;

    private Backend(Database db, SchoolKeys keys, Path folder) {
        this.db = db;
        this.keys = keys;
        students = new StudentRepo(db);
        cards = new CardRepo(db);
        menu = new MenuRepo(db);
        orders = new OrderRepo(db);
        TransactionRepo transactions = new TransactionRepo(db);
        access = new Access(db);
        audit = access.audit();
        ledger = new Ledger(db, cards, transactions, audit, folder);
        money = new MoneyService(db, access, cards, transactions, orders, ledger, keys);
        reports = new ReportService(access, new ReportRepo(db), transactions, cards);
        issuance = new IssuanceService(access, students, cards, money, keys);
        auth = new CardAuthService(cards, audit);
        holders = new HolderService(db, access, students, cards, ledger, keys);
    }

    public static Backend open(AppConfig config) {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        Database db = new Database(config);
        try {
            Backend backend = new Backend(db, keys, config.folder());
            backend.students.addSamplesIfEmpty();
            backend.menu.addSamplesIfEmpty();
            backend.ledger.flush();   // biên nhận cất tạm từ lần CSDL lỗi trước
            return backend;
        } catch (RuntimeException e) {
            db.close();
            throw e;
        }
    }

    public String databaseName() {
        return db.name();
    }

    public StudentRepo students() {
        return students;
    }

    public CardRepo cards() {
        return cards;
    }

    AuditRepo audit() {
        return audit;
    }

    public OrderRepo orders() {
        return orders;
    }

    public List<MenuItem> menu() {
        return menu.all();
    }

    public void saveMenuItem(MenuItem item) {
        access.require(Role.ADMIN);
        menu.save(item);
        audit.add(Action.SAVE_MENU, null, item.name() + ", " + Money.text(item.price())
                + (item.available() ? "" : ", tạm hết"));
    }

    public Access access() {
        return access;
    }

    public MoneyService money() {
        return money;
    }

    public ReportService reports() {
        return reports;
    }

    public IssuanceService issuance() {
        return issuance;
    }

    public CardAuthService auth() {
        return auth;
    }

    public HolderService holders() {
        return holders;
    }

    /** Mở PUK đã cất lúc phát hành. Lần nào cũng ghi nhật ký vì ai có PUK là đặt lại được PIN. */
    public char[] readPuk(long cardId) {
        access.require(Role.ADMIN);
        char[] puk = keys.openPuk(cardId, cards.sealedPuk(cardId));
        audit.add(Action.READ_PUK, cardId, "Mở PUK để mở khóa thẻ");
        return puk;
    }

    public void setLost(long cardId, boolean lost) {
        access.require(Role.ADMIN);
        if (!cards.setLost(cardId, lost)) {
            throw new DataException("Chỉ báo mất được thẻ đang hoạt động, và chỉ bỏ báo mất được thẻ đã báo mất");
        }
        audit.add(lost ? Action.REPORT_LOST : Action.CANCEL_LOST, cardId, lost ? "Chủ thẻ báo mất" : "Đã tìm thấy thẻ");
    }

    /** Vô hiệu vĩnh viễn thẻ đang cắm. Số dư còn lại chuyển sang thẻ mới khi cấp lại. */
    public void terminate(CardDesk desk) throws CardOpException {
        access.require(Role.ADMIN);
        long cardId = desk.terminate(keys.signer());
        cards.terminate(cardId);
        audit.add(Action.TERMINATE, cardId, "Vô hiệu vĩnh viễn");
    }

    @Override
    public void close() {
        db.close();
    }
}
