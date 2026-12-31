package canteen.desktop.data;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Bảng audit_log: việc nhạy cảm nào cũng để lại một dòng. */
public final class AuditRepo {

    public enum Action { ISSUE, FORGED_CARD, READ_PUK, UPDATE_PROFILE, SET_PHONE, REPORT_LOST, CANCEL_LOST }

    public record Entry(Action action, Long cardId, String detail, LocalDateTime at) { }

    private final Database db;

    public AuditRepo(Database db) {
        this.db = db;
    }

    public void add(Action action, long cardId, String detail) {
        db.update("INSERT INTO audit_log (action, card_id, detail, created_at) VALUES (?, ?, ?, ?)",
                action.name(), cardId, detail, LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
    }

    public List<Entry> latest(int count) {
        return db.query("SELECT action, card_id, detail, created_at FROM audit_log ORDER BY id DESC LIMIT ?",
                r -> new Entry(Action.valueOf(r.getString(1)), r.getLong(2), r.getString(3),
                        r.getObject(4, LocalDateTime.class)), count);
    }
}
