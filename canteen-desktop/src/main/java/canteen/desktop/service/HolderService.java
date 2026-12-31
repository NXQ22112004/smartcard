package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.CardStatus;
import canteen.api.ProfileRecord;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.Database;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.Student;
import canteen.desktop.data.StudentRepo;
import canteen.link.CardSession;
import canteen.link.ProfileService;
import canteen.link.ProfileService.CardHolder;

/**
 * Hồ sơ chủ thẻ ở hai nơi: trên thẻ và trong CSDL. Luôn ghi thẻ trước rồi mới ghi CSDL;
 * CSDL lỗi giữa chừng thì lần đọc thẻ sau tự sửa lại cho khớp với thẻ.
 */
public final class HolderService {

    private final Database db;
    private final StudentRepo students;
    private final CardRepo cards;
    private final AuditRepo audit;
    private final SchoolKeys keys;
    private final Access access;
    private final Ledger ledger;

    HolderService(Database db, Access access, StudentRepo students, CardRepo cards, Ledger ledger, SchoolKeys keys) {
        this.db = db;
        this.students = students;
        this.cards = cards;
        this.access = access;
        this.ledger = ledger;
        audit = access.audit();
        this.keys = keys;
    }

    /** Cần phiên PIN. */
    public CardHolder read(CardSession session) throws CardOpException {
        CardHolder holder = new ProfileService(session).read();
        saveToDatabase(session.lastStatus(), holder.profile());
        return holder;
    }

    /** Chủ thẻ tự đổi số điện thoại, chỉ cần PIN. */
    public ProfileRecord setPhone(CardSession session, String phone) throws CardOpException {
        ProfileService card = new ProfileService(session);
        card.setPhone(phone);
        return saved(session, card, AuditRepo.Action.SET_PHONE, "Chủ thẻ tự đổi SĐT");
    }

    /** Phòng quản lý sửa hồ sơ: thẻ đòi cả PIN của chủ thẻ lẫn chữ ký của trường. */
    public ProfileRecord update(CardSession session, ProfileRecord profile) throws CardOpException {
        access.require(Role.ADMIN);
        ledger.reconcile(session);   // lệnh này làm counter tăng, phải khớp sổ trước đã
        ProfileService card = new ProfileService(session);
        card.update(profile, keys.signer());
        cards.saveCounter(id(session.lastStatus()), session.lastStatus().counter() + 1);
        return saved(session, card, AuditRepo.Action.UPDATE_PROFILE, "Lớp " + profile.className() + ", khoa "
                + profile.faculty() + ", hạn " + profile.expiry().format(ProfileForm.DATE));
    }

    /** Đọc lại từ thẻ để chắc chắn thẻ đã ghi đúng, rồi mới ghi sổ. */
    private ProfileRecord saved(CardSession session, ProfileService card, AuditRepo.Action action, String detail)
            throws CardOpException {
        ProfileRecord now = card.readProfile();
        CardStatus status = session.status();
        saveToDatabase(status, now);
        audit.add(action, id(status), detail);
        return now;
    }

    private void saveToDatabase(CardStatus status, ProfileRecord profile) {
        db.transaction(() -> {
            students.save(Student.of(profile));
            cards.saveExpiry(id(status), profile.expiry());
        });
    }

    private static long id(CardStatus status) {
        return Long.parseUnsignedLong(status.cardId(), 16);
    }
}
