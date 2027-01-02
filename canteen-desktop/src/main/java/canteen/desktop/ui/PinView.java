package canteen.desktop.ui;

import canteen.desktop.ui.PinGate.Customer;
import canteen.link.PinService;
import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;

/** Mở và đóng phiên PIN. Mở ở đây rồi thì các màn khác của chủ thẻ không hỏi lại. */
public final class PinView implements Views.Screen {

    private final AppModel model;

    @FXML private PinGate gate;
    @FXML private Node session;
    @FXML private Label owner;
    @FXML private Label tries;

    public PinView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        gate.setTitle("PIN 6 số");
        gate.setGreeting("PIN đúng. Phiên PIN mở cho đến khi rút thẻ, đăng xuất hoặc trả tiền xong.");
        gate.guard(model, session, this::show, () -> owner.setText(""));
        tries.textProperty().bind(Bindings.createStringBinding(() -> model.statusProperty().get() == null
                ? "Hãy cắm thẻ trước" : "Còn " + model.statusProperty().get().pinTries() + " lần thử",
                model.statusProperty()));
    }

    private void show(Customer found) {
        owner.setText(found.holder().profile().fullName());
    }

    @FXML
    private void logout() {
        model.onCard(card -> {
            new PinService(card).logout();
            return null;
        }, done -> {
            model.setPinOpen(false);
            model.say("Đã đóng phiên PIN");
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
