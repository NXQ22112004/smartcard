package canteen.desktop.ui;

import canteen.link.PinService;
import javafx.fxml.FXML;

/** Chủ thẻ tự đổi PIN. */
public final class ChangePinView implements Views.Screen {

    private final AppModel model;

    @FXML private PinField oldPin;
    @FXML private PinField newPin;
    @FXML private PinField again;
    @FXML private PinPad pad;

    public ChangePinView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        pad.attach(oldPin, newPin, again);
    }

    @FXML
    private void confirm() {
        char[] from;
        char[] to;
        try {
            from = oldPin.value("PIN hiện tại");
            to = PinField.confirmed(newPin, again);
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        pad.reset();
        model.onCard(session -> {
            new PinService(session).change(from, to);
            return null;
        }, done -> {
            model.setPinOpen(false);
            model.say("Đã đổi PIN. PIN cũ không còn dùng được, lần sau hãy nhập PIN mới.");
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
