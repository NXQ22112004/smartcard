package canteen.desktop.data;

import java.util.List;
import java.util.Optional;
import org.mindrot.jbcrypt.BCrypt;

/** Bảng staff. Mật khẩu chỉ lưu dạng băm BCrypt. */
public final class StaffRepo {

    public enum Role {
        ADMIN("Quản trị"),
        CASHIER("Thu ngân");

        private final String label;

        Role(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Staff(int id, String username, Role role) { }

    private record Login(Staff staff, String hash) { }

    private final Database db;

    public StaffRepo(Database db) {
        this.db = db;
    }

    public void add(String username, String password, Role role) {
        db.update("INSERT INTO staff (username, password_hash, role) VALUES (?, ?, ?)",
                username, BCrypt.hashpw(password, BCrypt.gensalt()), role.name());
    }

    public List<Staff> all() {
        return db.query("SELECT id, username, role FROM staff ORDER BY username",
                r -> new Staff(r.getInt(1), r.getString(2), Role.valueOf(r.getString(3))));
    }

    public void setPassword(int id, String password) {
        db.update("UPDATE staff SET password_hash = ? WHERE id = ?", BCrypt.hashpw(password, BCrypt.gensalt()), id);
    }

    /** Rỗng nếu sai tên hoặc sai mật khẩu; không nói rõ sai cái nào. */
    public Optional<Staff> login(String username, String password) {
        return db.query("SELECT id, username, role, password_hash FROM staff WHERE username = ?",
                        r -> new Login(new Staff(r.getInt(1), r.getString(2), Role.valueOf(r.getString(3))), r.getString(4)),
                        username).stream()
                .filter(found -> BCrypt.checkpw(password, found.hash()))
                .map(Login::staff)
                .findFirst();
    }
}
