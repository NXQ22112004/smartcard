package canteen.desktop.ui;

import canteen.api.ProfileRecord;
import canteen.desktop.service.ProfileForm;
import java.time.LocalDate;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/** Phòng quản lý sửa lớp, khoa, hạn thẻ. Thẻ chỉ nhận khi có cả PIN của chủ thẻ lẫn chữ ký của trường. */
public final class EditView implements Views.Screen {

    private final AppModel model;
    private ProfileRecord current;

    @FXML private PinGate gate;
    @FXML private Node form;
    @FXML private Label owner;
    @FXML private TextField className;
    @FXML private ComboBox<String> faculty;
    @FXML private TextField expiry;

    public EditView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        faculty.getItems().setAll(ProfileForm.FACULTIES);
        gate.guard(model, form, found -> show(found.holder().profile()), this::clear);
    }

    private void clear() {
        current = null;
        owner.setText("");
        className.clear();
        faculty.setValue(null);
        faculty.getEditor().clear();
        expiry.clear();
    }

    private void show(ProfileRecord p) {
        current = p;
        owner.setText(p.fullName() + " · " + p.studentId());
        className.setText(p.className());
        faculty.setValue(p.faculty());
        expiry.setText(p.expiry().format(ProfileForm.DATE));
    }

    @FXML
    private void save() {
        ProfileRecord edited;
        try {
            edited = new ProfileForm(current.studentId(), current.fullName(), current.birthDate().format(ProfileForm.DATE),
                    className.getText(), faculty.getEditor().getText(), current.phone(), current.type(),
                    expiry.getText()).toRecord(LocalDate.now());
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        if (edited.equals(current)) {
            model.warn("Chưa có gì thay đổi");
            return;
        }
        model.onCard(session -> model.backend().holders().update(session, edited), now -> {
            show(now);
            model.say("Thẻ đã kiểm chữ ký của trường và ghi hồ sơ mới. Counter tăng 1, lệnh này không gửi lại được nữa.");
        });
    }

    @Override
    public void shown() {
        gate.enter();
    }

    @Override
    public void hidden() {
        gate.leave();
    }
}
