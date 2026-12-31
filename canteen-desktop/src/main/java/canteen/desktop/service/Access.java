package canteen.desktop.service;

import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.AuditRepo.Action;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.StaffRepo;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StaffRepo.Staff;
import java.util.List;

/**
 * Đăng nhập và phân quyền. Dịch vụ nào cần quyền thì tự gọi {@link #require}, không trông vào việc
 * màn hình đã giấu nút hay chưa.
 */
public final class Access {

    public static final int PASSWORD_MIN = 8;

    private final StaffRepo repo;
    private final AuditRepo audit;
    private volatile Staff current;

    Access(Database db) {
        repo = new StaffRepo(db);
        audit = new AuditRepo(db, this::currentId);
    }

    AuditRepo audit() {
        return audit;
    }

    /** Người đang đăng nhập, null nếu không có ai. */
    public Staff current() {
        return current;
    }

    private Integer currentId() {
        Staff staff = current;
        return staff == null ? null : staff.id();
    }

    Staff require(Role... allowed) {
        Staff staff = current;
        if (staff == null) {
            throw new DataException("Việc này cần nhân viên đăng nhập trước");
        }
        if (!List.of(allowed).contains(staff.role())) {
            throw new DataException("Tài khoản " + staff.username() + " (" + staff.role().label()
                    + ") không có quyền làm việc này");
        }
        return staff;
    }

    /** CSDL mới tinh, chưa có tài khoản nào. */
    public boolean isEmpty() {
        return repo.all().isEmpty();
    }

    /** Chỉ dùng được đúng một lần, khi chưa có tài khoản nào. */
    public Staff createFirstAdmin(String username, String password) {
        if (!isEmpty()) {
            throw new DataException("Đã có tài khoản rồi, hãy đăng nhập");
        }
        add(username, password, Role.ADMIN);
        return login(username, password);
    }

    public Staff login(String username, String password) {
        Staff staff = repo.login(username.strip(), password).orElse(null);
        if (staff == null) {
            audit.add(Action.LOGIN_FAILED, null, "Tên đã gõ: " + username.strip());
            throw new DataException("Sai tên đăng nhập hoặc mật khẩu");
        }
        current = staff;
        audit.add(Action.LOGIN, null, staff.role().label());
        return staff;
    }

    public void logout() {
        current = null;
    }

    public List<Staff> staff() {
        require(Role.ADMIN);
        return repo.all();
    }

    public void create(String username, String password, Role role) {
        require(Role.ADMIN);
        add(username, password, role);
        audit.add(Action.SAVE_STAFF, null, "Thêm " + username.strip() + " (" + role.label() + ")");
    }

    public void setPassword(Staff staff, String password) {
        require(Role.ADMIN);
        checkPassword(password);
        repo.setPassword(staff.id(), password);
        audit.add(Action.SAVE_STAFF, null, "Đặt lại mật khẩu cho " + staff.username());
    }

    private void add(String username, String password, Role role) {
        String name = username.strip();
        if (!name.matches("[A-Za-z0-9._-]{3,30}")) {
            throw new IllegalArgumentException("Tên đăng nhập gồm 3–30 chữ không dấu, số, dấu chấm hoặc gạch");
        }
        checkPassword(password);
        if (repo.all().stream().anyMatch(s -> s.username().equalsIgnoreCase(name))) {
            throw new IllegalArgumentException("Đã có tài khoản tên " + name);
        }
        repo.add(name, password, role);
    }

    private static void checkPassword(String password) {
        if (password.length() < PASSWORD_MIN) {
            throw new IllegalArgumentException("Mật khẩu phải có ít nhất " + PASSWORD_MIN + " ký tự");
        }
    }
}
