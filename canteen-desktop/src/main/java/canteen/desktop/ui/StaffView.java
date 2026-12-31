package canteen.desktop.ui;

import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StaffRepo.Staff;
import java.util.concurrent.Callable;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

/** Quản trị viên thêm tài khoản và đặt lại mật khẩu cho nhân viên. */
public final class StaffView implements Views.Screen {

    private final AppModel model;

    @FXML private TableView<Staff> table;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private ComboBox<Role> role;
    @FXML private PasswordField newPassword;
    @FXML private Button reset;

    public StaffView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        Tables.text(table, "Tên đăng nhập", 180, Staff::username);
        Tables.text(table, "Quyền", 120, s -> s.role().label());
        role.getItems().setAll(Role.values());
        role.setValue(Role.CASHIER);
        role.setConverter(new StringConverter<>() {
            @Override
            public String toString(Role r) {
                return r == null ? "" : r.label();
            }

            @Override
            public Role fromString(String text) {
                return null;   // ô này chỉ để chọn, không gõ
            }
        });
        reset.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
    }

    @FXML
    private void add() {
        String name = username.getText();
        String secret = password.getText();
        Role chosen = role.getValue();
        change(() -> {
            model.backend().access().create(name, secret, chosen);
            return null;
        }, "Đã thêm tài khoản " + name.strip());
    }

    @FXML
    private void resetPassword() {
        Staff chosen = table.getSelectionModel().getSelectedItem();
        String secret = newPassword.getText();
        change(() -> {
            model.backend().access().setPassword(chosen, secret);
            return null;
        }, "Đã đặt lại mật khẩu cho " + chosen.username());
    }

    private void change(Callable<Void> work, String message) {
        model.background(work, done -> {
            clear();
            model.say(message);
            shown();
        });
    }

    private void clear() {
        username.clear();
        password.clear();
        newPassword.clear();
    }

    @Override
    public void shown() {
        model.background(() -> model.backend().access().staff(), table.getItems()::setAll);
    }

    @Override
    public void hidden() {
        clear();
    }
}
