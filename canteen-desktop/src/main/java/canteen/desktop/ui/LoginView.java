package canteen.desktop.ui;

import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** Đăng nhập nhân viên. CSDL chưa có tài khoản nào thì thành màn tạo quản trị viên đầu tiên. */
public final class LoginView implements Views.Screen {

    private final AppModel model;
    private boolean firstRun;

    @FXML private Label title;
    @FXML private Label hint;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private Label againLabel;
    @FXML private PasswordField again;
    @FXML private Button enter;

    public LoginView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        for (Node item : List.of(againLabel, again)) {
            item.managedProperty().bind(item.visibleProperty());
        }
        setFirstRun(false);
        model.databaseProperty().addListener(o -> check());   // vừa mở được CSDL sau lần lỗi
    }

    private void check() {
        model.background(() -> model.backendReady() && model.backend().access().isEmpty(), this::setFirstRun);
    }

    private void setFirstRun(boolean first) {
        firstRun = first;
        title.setText(first ? "Tạo tài khoản quản trị đầu tiên" : "Nhân viên đăng nhập");
        hint.setText(first ? "CSDL còn mới, chưa có tài khoản nào. Tài khoản này có toàn quyền; thêm thu ngân sau ở màn"
                + " Nhân viên. Mật khẩu ít nhất 8 ký tự." : "Chủ thẻ không cần đăng nhập: dùng các mục trong nhóm CHỦ THẺ.");
        againLabel.setVisible(first);
        again.setVisible(first);
        enter.setText(first ? "Tạo và đăng nhập" : "Đăng nhập");
    }

    @FXML
    private void enter() {
        String secret = password.getText();
        if (firstRun && !secret.equals(again.getText())) {
            model.warn("Hai lần nhập mật khẩu không giống nhau");
            return;
        }
        password.clear();
        again.clear();
        model.login(username.getText(), secret, firstRun);
    }

    @Override
    public void shown() {
        check();
    }

    @Override
    public void hidden() {
        password.clear();
        again.clear();
    }
}
