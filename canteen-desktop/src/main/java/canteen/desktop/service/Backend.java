package canteen.desktop.service;

import canteen.desktop.data.AppConfig;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.AuditRepo.Action;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StudentRepo;

/** CSDL, kho khóa và các dịch vụ dùng chúng, mở một lần lúc phần mềm khởi động. */
public final class Backend implements AutoCloseable {

    private final Database db;
    private final SchoolKeys keys;
    private final StudentRepo students;
    private final CardRepo cards;
    private final AuditRepo audit;
    private final IssuanceService issuance;
    private final CardAuthService auth;
    private final HolderService holders;

    private Backend(Database db, SchoolKeys keys) {
        this.db = db;
        this.keys = keys;
        students = new StudentRepo(db);
        cards = new CardRepo(db);
        audit = new AuditRepo(db);
        issuance = new IssuanceService(students, cards, audit, keys);
        auth = new CardAuthService(cards, audit);
        holders = new HolderService(db, students, cards, audit, keys);
    }

    public static Backend open(AppConfig config) {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        Database db = new Database(config);
        try {
            Backend backend = new Backend(db, keys);
            backend.students.addSamplesIfEmpty();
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

    public AuditRepo audit() {
        return audit;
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
        char[] puk = keys.openPuk(cardId, cards.sealedPuk(cardId));
        audit.add(Action.READ_PUK, cardId, "Mở PUK để mở khóa thẻ");
        return puk;
    }

    public void setLost(long cardId, boolean lost) {
        if (!cards.setLost(cardId, lost)) {
            throw new DataException("Chỉ báo mất được thẻ đang hoạt động, và chỉ bỏ báo mất được thẻ đã báo mất");
        }
        audit.add(lost ? Action.REPORT_LOST : Action.CANCEL_LOST, cardId, lost ? "Chủ thẻ báo mất" : "Đã tìm thấy thẻ");
    }

    @Override
    public void close() {
        db.close();
    }
}
