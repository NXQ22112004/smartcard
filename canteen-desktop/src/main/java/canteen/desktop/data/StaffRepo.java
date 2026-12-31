package canteen.desktop.data;

import java.util.Optional;
import org.mindrot.jbcrypt.BCrypt;

/** Bảng staff. Mật khẩu chỉ lưu dạng băm BCrypt. Màn đăng nhập dùng lớp này ở đợt 3. */
public final class StaffRepo {

    public enum Role { ADMIN, CASHIER }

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
