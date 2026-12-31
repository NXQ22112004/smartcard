package canteen.desktop.ui;

import canteen.link.PinService;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

/** Nhập PIN để mở phiên làm việc với thẻ. */
public final class PinView implements Views.Screen {

    private final AppModel model;

    @FXML private PinField pin;
    @FXML private PinPad pad;
    @FXML private Label tries;
    @FXML private Button logout;

    public PinView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        pad.attach(pin);
        logout.disableProperty().bind(model.pinOpenProperty().not());
        tries.textProperty().bind(Bindings.createStringBinding(() -> model.statusProperty().get() == null
                ? "Hãy cắm thẻ trước" : "Còn " + model.statusProperty().get().pinTries() + " lần thử",
                model.statusProperty()));
    }

    @FXML
    private void confirm() {
        char[] typed;
        try {
            typed = pin.value("PIN");
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        pad.reset();
        model.onCard(session -> {
            new PinService(session).verify(typed);
            return model.backend().money().open(session);
        }, ledger -> {
            model.setPinOpen(true);
            PinGate.tell(model, ledger, "PIN đúng. Phiên PIN mở cho đến khi rút thẻ, đăng xuất hoặc trả tiền xong.");
        }, error -> pin.requestFocus());
    }

    @FXML
    private void logout() {
        model.onCard(session -> {
            new PinService(session).logout();
            return null;
        }, done -> {
            model.setPinOpen(false);
            model.say("Đã đóng phiên PIN");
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
