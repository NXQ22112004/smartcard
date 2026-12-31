package canteen.desktop.data;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Supplier;

/** Bảng audit_log: việc nhạy cảm nào cũng để lại một dòng. */
public final class AuditRepo {

    public enum Action {
        ISSUE("Phát hành thẻ"),
        FORGED_CARD("THẺ GIẢ"),
        READ_PUK("Xem PUK"),
        UPDATE_PROFILE("Sửa hồ sơ"),
        SET_PHONE("Đổi SĐT"),
        REPORT_LOST("Báo mất"),
        CANCEL_LOST("Bỏ báo mất"),
        /** Thẻ và sổ lệch nhau: counter nhảy, số dư khác, giao dịch lạ. */
        MISMATCH("THẺ LỆCH SỔ"),
        SET_LIMIT("Đổi hạn mức"),
        TERMINATE("Vô hiệu thẻ"),
        LOGIN("Đăng nhập"),
        LOGIN_FAILED("Đăng nhập sai"),
        SAVE_STAFF("Sửa tài khoản"),
        SAVE_MENU("Sửa thực đơn");

        private final String label;

        Action(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Việc phải có người xem lại ngay. */
        public boolean isAlert() {
            return this == FORGED_CARD || this == MISMATCH;
        }
    }

    /** {@code staff} null nếu lúc đó không có ai đăng nhập. */
    public record Entry(Action action, Long cardId, String staff, String detail, LocalDateTime at) { }

    private static final int DETAIL_MAX = 200;

    private final Database db;
    private final Supplier<Integer> currentStaff;

    /** @param currentStaff mã nhân viên đang đăng nhập, null nếu không có ai */
    public AuditRepo(Database db, Supplier<Integer> currentStaff) {
        this.db = db;
        this.currentStaff = currentStaff;
    }

    /** @param cardId null nếu việc này không liên quan tới thẻ nào */
    public void add(Action action, Long cardId, String detail) {
        db.update("INSERT INTO audit_log (staff_id, action, card_id, detail, created_at) VALUES (?, ?, ?, ?, ?)",
                currentStaff.get(), action.name(), cardId, detail.substring(0, Math.min(detail.length(), DETAIL_MAX)),
                LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
    }

    public List<Entry> latest(int count) {
        return db.query("SELECT a.action, a.card_id, s.username, a.detail, a.created_at FROM audit_log a"
                        + " LEFT JOIN staff s ON s.id = a.staff_id ORDER BY a.id DESC LIMIT ?",
                r -> new Entry(Action.valueOf(r.getString(1)), r.getObject(2, Long.class), r.getString(3), r.getString(4),
                        r.getObject(5, LocalDateTime.class)), count);
    }
}
