package canteen.desktop.ui;

import canteen.link.PinService;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

/** Phòng quản lý nhập PUK, chủ thẻ đặt PIN mới. */
public final class UnblockView implements Views.Screen {

    private final AppModel model;

    @FXML private PinField puk;
    @FXML private PinField newPin;
    @FXML private PinField again;
    @FXML private PinPad pad;
    @FXML private Label tries;

    public UnblockView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        pad.attach(puk, newPin, again);
        tries.textProperty().bind(Bindings.createStringBinding(() -> model.statusProperty().get() == null
                ? "Hãy cắm thẻ trước" : "PUK còn " + model.statusProperty().get().pukTries()
                + " lần thử. Hết lượt là thẻ vô hiệu vĩnh viễn.", model.statusProperty()));
    }

    /** Tra PUK đã cất lúc phát hành. Ô nhập vẫn che; mỗi lần tra đều ghi vào nhật ký hệ thống. */
    @FXML
    private void fetchPuk() {
        model.onCard(session -> new String(model.backend().readPuk(
                Long.parseUnsignedLong(session.lastStatus().cardId(), 16))), code -> {
            puk.setText(code);
            newPin.requestFocus();
            model.say("Đã lấy PUK từ CSDL. Mời chủ thẻ đặt PIN mới.");
        });
    }

    @FXML
    private void confirm() {
        char[] code;
        char[] to;
        try {
            code = puk.value("PUK");
            to = PinField.confirmed(newPin, again);
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        pad.reset();
        model.onCard(session -> {
            new PinService(session).unblock(code, to);
            return null;
        }, done -> {
            model.setPinOpen(false);
            model.say("Đã mở khóa và đặt PIN mới. Dữ liệu trên thẻ còn nguyên.");
        });
    }

    @Override
    public void shown() {
        pad.reset();
    }

    @Override
    public void hidden() {
        pad.reset();
    }
}
