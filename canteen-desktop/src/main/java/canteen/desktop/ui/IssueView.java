package canteen.desktop.ui;

import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.desktop.data.Student;
import canteen.desktop.service.IssuanceService.IssuedCard;
import canteen.desktop.service.Money;
import canteen.desktop.service.PhotoCodec;
import canteen.desktop.service.ProfileForm;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.time.LocalDate;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

/** Phát hành thẻ, 4 bước: thông tin, ảnh, PIN, kết quả. */
public final class IssueView implements Views.Screen {

    private static final byte[] NO_PHOTO = new byte[0];

    private final AppModel model;
    private int step;
    private ProfileRecord profile;
    private BufferedImage picture;
    private byte[] photo = NO_PHOTO;

    @FXML private HBox steps;
    @FXML private Node infoPane;
    @FXML private Node photoPane;
    @FXML private Node pinPane;
    @FXML private Node resultPane;
    @FXML private Button back;
    @FXML private Button next;

    @FXML private ComboBox<Student> picker;
    @FXML private TextField studentId;
    @FXML private TextField fullName;
    @FXML private TextField birthDate;
    @FXML private TextField className;
    @FXML private ComboBox<String> faculty;
    @FXML private TextField phone;
    @FXML private RadioButton student;
    @FXML private RadioButton staff;
    @FXML private TextField expiry;

    @FXML private ImageView preview;
    @FXML private Label photoInfo;
    @FXML private Button rotate;
    @FXML private Button removePhoto;

    @FXML private PinField pin;
    @FXML private PinField again;
    @FXML private PinPad pad;

    @FXML private Label resultName;
    @FXML private Label resultId;
    @FXML private Label resultPuk;
    @FXML private Label resultMoney;

    public IssueView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        faculty.getItems().setAll(ProfileForm.FACULTIES);
        picker.setConverter(new StringConverter<>() {
            @Override
            public String toString(Student s) {
                return s == null ? "" : s.studentId() + " · " + s.fullName();
            }

            @Override
            public Student fromString(String text) {
                return null;   // ô này chỉ để chọn, không gõ
            }
        });
        picker.valueProperty().addListener((o, was, now) -> {
            if (now != null) {
                fill(now);
            }
        });
        pad.attach(pin, again);
        back.managedProperty().bind(back.visibleProperty());
        resultMoney.managedProperty().bind(resultMoney.visibleProperty());
        restart();
    }

    private void restart() {
        for (TextField field : List.of(studentId, fullName, birthDate, className, phone)) {
            field.clear();
        }
        picker.setValue(null);
        faculty.setValue(ProfileForm.FACULTIES.get(0));
        student.setSelected(true);
        expiry.setText(LocalDate.now().plusYears(4).format(ProfileForm.DATE));
        profile = null;
        resultPuk.setText("");
        usePicture(null);
        go(0);
    }

    private void fill(Student s) {
        studentId.setText(s.studentId());
        fullName.setText(s.fullName());
        birthDate.setText(s.birthDate().format(ProfileForm.DATE));
        className.setText(s.className());
        faculty.setValue(s.faculty());
        phone.setText(s.phone());
        (s.type() == ProfileRecord.Type.STAFF ? staff : student).setSelected(true);
    }

    // ---- Đi qua các bước ----

    private void go(int target) {
        step = target;
        List<Node> panes = List.of(infoPane, photoPane, pinPane, resultPane);
        for (int i = 0; i < panes.size(); i++) {
            panes.get(i).setVisible(i == step);
            Node mark = steps.getChildren().get(i);
            mark.getStyleClass().remove("step-now");
            if (i == step) {
                mark.getStyleClass().add("step-now");
            }
        }
        back.setVisible(step == 1 || step == 2);
        next.setText(switch (step) {
            case 2 -> "Phát hành thẻ";
            case 3 -> "Phát hành thẻ khác";
            default -> "Tiếp tục";
        });
        if (step == 2) {
            pad.reset();
        }
    }

    @FXML
    private void back() {
        model.quiet();
        go(step - 1);
    }

    @FXML
    private void next() {
        model.quiet();
        try {
            switch (step) {
                case 0 -> {
                    requireBlankCard();
                    profile = readForm();
                    go(1);
                }
                case 1 -> go(2);
                case 2 -> issue();
                default -> restart();
            }
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
        }
    }

    /** Báo ngay từ đầu, đừng để nhập xong hết mới biết thẻ không dùng được. */
    private void requireBlankCard() {
        CardStatus card = model.statusProperty().get();
        if (card == null || card.state() != CardState.BLANK) {
            throw new IllegalArgumentException(card == null ? "Hãy cắm một thẻ trắng trước"
                    : "Thẻ đang cắm đã phát hành. Rút ra và cắm một thẻ trắng.");
        }
    }

    private ProfileRecord readForm() {
        return new ProfileForm(studentId.getText(), fullName.getText(), birthDate.getText(), className.getText(),
                faculty.getEditor().getText(), phone.getText(),
                staff.isSelected() ? ProfileRecord.Type.STAFF : ProfileRecord.Type.STUDENT,
                expiry.getText()).toRecord(LocalDate.now());
    }

    // ---- Ảnh ----

    @FXML
    private void choosePhoto() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Chọn ảnh chủ thẻ");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Ảnh JPG, PNG", "*.jpg", "*.jpeg", "*.png"));
        File file = chooser.showOpenDialog(preview.getScene().getWindow());
        if (file != null) {
            loadPhoto(file);
        }
    }

    /** Ảnh điện thoại nặng vài MB, đọc trên luồng nền cho khỏi khựng. */
    void loadPhoto(File file) {
        model.background(() -> PhotoCodec.read(file), image -> {
            model.quiet();
            usePicture(image);
        });
    }

    @FXML
    private void rotatePhoto() {
        usePicture(PhotoCodec.rotate(picture));
    }

    @FXML
    private void removePhoto() {
        usePicture(null);
    }

    private void usePicture(BufferedImage image) {
        picture = image;
        photo = image == null ? NO_PHOTO : PhotoCodec.toCardJpeg(image);
        preview.setImage(image == null ? null : new Image(new ByteArrayInputStream(photo)));
        rotate.setDisable(image == null);
        removePhoto.setDisable(image == null);
        photoInfo.setText(image == null ? "Chưa có ảnh. Có thể bỏ qua bước này."
                : photo.length + " / " + Commands.PHOTO_MAX + " byte, ghi xuống thẻ thành "
                + (photo.length + Commands.PHOTO_BLOCK - 1) / Commands.PHOTO_BLOCK + " khối");
    }

    // ---- Ghi thẻ ----

    private void issue() {
        char[] secret = PinField.confirmed(pin, again);
        pad.reset();
        model.say("Đang phát hành, thẻ đang sinh khóa RSA. Đừng rút thẻ.");
        ProfileRecord owner = profile;
        byte[] picked = photo;
        model.onCard(session -> model.backend().issuance().issue(session, owner, picked, secret), this::showResult);
    }

    private void showResult(IssuedCard card) {
        resultName.setText(profile.fullName() + " · " + profile.studentId());
        resultId.setText(card.cardId());
        resultPuk.setText(card.puk());
        resultMoney.setText(card.moved() > 0 ? "Đã chuyển " + Money.text(card.moved()) + " từ thẻ cũ sang."
                : card.toMove() > 0 ? "Thẻ cũ còn " + Money.text(card.toMove()) + " chưa chuyển được, làm nốt ở màn Nạp tiền."
                : "");
        resultMoney.setVisible(!resultMoney.getText().isEmpty());
        model.say("Phát hành xong. Thẻ đã chuyển sang Hoạt động.");
        go(3);
    }

    @Override
    public void shown() {
        if (step == 2) {
            pad.reset();
        }
        if (step == 0 && picker.getValue() == null) {
            loadStudents();
        }
    }

    /** Đọc danh sách mỗi lần mở ô chọn, để thấy người vừa được thêm. */
    private void loadStudents() {
        model.background(() -> model.backendReady() ? model.backend().students().all() : List.<Student>of(),
                found -> picker.getItems().setAll(found));
    }

    /** Rời màn hình thì xóa PIN đang gõ dở; PUK chỉ hiện một lần. */
    @Override
    public void hidden() {
        pad.reset();
        if (step == 3) {
            restart();
        }
    }
}
