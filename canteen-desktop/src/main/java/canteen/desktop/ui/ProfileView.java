package canteen.desktop.ui;

import canteen.api.ProfileRecord;
import canteen.desktop.service.ProfileForm;
import canteen.desktop.ui.PinGate.Customer;
import canteen.link.ProfileService.CardHolder;
import java.io.ByteArrayInputStream;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

/** Hồ sơ và ảnh đọc trực tiếp từ thẻ. */
public final class ProfileView implements Views.Screen {

    private final AppModel model;

    @FXML private PinGate gate;
    @FXML private Node details;
    @FXML private ImageView photo;
    @FXML private Label noPhoto;
    @FXML private Label fullName;
    @FXML private Label studentId;
    @FXML private Label birthDate;
    @FXML private Label className;
    @FXML private Label faculty;
    @FXML private Label phone;
    @FXML private Label type;
    @FXML private Label expiry;
    @FXML private TextField newPhone;

    public ProfileView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        gate.guard(model, details, this::open, this::clear);
    }

    private void open(Customer found) {
        show(found.holder());
    }

    @FXML
    private void read() {
        clear();
        model.onCard(session -> model.backend().holders().read(session), holder -> {
            show(holder);
            model.say(holder.photo().length == 0 ? "Đã đọc hồ sơ từ thẻ. Thẻ này không có ảnh."
                    : "Đã đọc hồ sơ và " + holder.photo().length + " byte ảnh từ thẻ");
        });
    }

    @FXML
    private void changePhone() {
        String number;
        try {
            number = ProfileForm.phoneNumber(newPhone.getText());
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        model.onCard(session -> model.backend().holders().setPhone(session, number), now -> {
            newPhone.clear();
            phone.setText(now.phone());
            model.say("Đã đổi SĐT trên thẻ và trong CSDL. Thẻ mã hóa lại hồ sơ bằng một IV mới.");
        });
    }

    private void show(CardHolder holder) {
        ProfileRecord p = holder.profile();
        fullName.setText(p.fullName());
        studentId.setText(p.studentId());
        birthDate.setText(p.birthDate().format(ProfileForm.DATE));
        className.setText(p.className());
        faculty.setText(p.faculty());
        phone.setText(p.phone());
        type.setText(p.type() == ProfileRecord.Type.STUDENT ? "Sinh viên" : "Cán bộ");
        expiry.setText(p.expiry().format(ProfileForm.DATE));
        boolean has = holder.photo().length > 0;
        photo.setImage(has ? new Image(new ByteArrayInputStream(holder.photo())) : null);
        noPhoto.setText("Không có ảnh");
        noPhoto.setVisible(!has);
    }

    /** Thông tin cá nhân không được sót lại sau khi rút thẻ hoặc đóng phiên PIN. */
    private void clear() {
        for (Label field : new Label[] {fullName, studentId, birthDate, className, faculty, phone, type, expiry}) {
            field.setText("—");
        }
        newPhone.clear();
        photo.setImage(null);
        noPhoto.setText("Chưa đọc thẻ");
        noPhoto.setVisible(true);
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
