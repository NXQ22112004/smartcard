package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.api.WalletState;
import canteen.desktop.data.TxRow;
import canteen.desktop.data.TxRow.Status;
import canteen.desktop.service.Ledger;
import canteen.desktop.service.Money;
import canteen.link.CardSession;
import canteen.link.PinService;
import canteen.link.ProfileService.CardHolder;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Ô nhập PIN dùng chung cho Bán hàng và Nạp tiền: đúng PIN là đối soát, mở ví và đọc chủ thẻ luôn. */
public final class PinGate extends VBox {

    /** Chủ thẻ đang đứng trước quầy. {@code oldBalance}: tiền còn ở thẻ cũ, chưa chuyển sang thẻ này. */
    record Customer(long cardId, CardHolder holder, Ledger.Opened ledger, int oldBalance) {
        WalletState wallet() {
            return ledger.wallet();
        }

        Image photo() {
            return holder.photo().length == 0 ? null : new Image(new ByteArrayInputStream(holder.photo()));
        }
    }

    private final PinField pin = new PinField();
    private final PinPad pad = new PinPad();
    private final Label title = new Label("Mời chủ thẻ nhập PIN");
    private final HBox actions = new HBox(8);
    private AppModel model;
    private Consumer<Customer> onOpen;

    public PinGate() {
        setSpacing(10);
        setMaxWidth(USE_PREF_SIZE);
        title.getStyleClass().add("subtitle");
        Button confirm = new Button("Xác nhận PIN");
        confirm.getStyleClass().add("primary");
        confirm.setOnAction(e -> verify());
        pin.setOnAction(e -> verify());
        pin.setId("gatePin");
        confirm.setId("gateConfirm");
        pin.setMaxWidth(214);
        actions.getChildren().add(confirm);
        getChildren().addAll(title, pin, pad, actions);
        getStyleClass().add("pin-gate");
        pad.attach(pin);
    }

    void use(AppModel owner, Consumer<Customer> next) {
        model = owner;
        onOpen = next;
    }

    void setTitle(String text) {
        title.setText(text);
    }

    /** Thêm một nút bên cạnh nút xác nhận. */
    void addAction(Button button) {
        actions.getChildren().add(button);
    }

    void reset() {
        pad.reset();
    }

    private void verify() {
        CardStatus card = model.statusProperty().get();
        if (card != null && card.state() == CardState.BLANK) {
            model.warn("Thẻ đang cắm chưa phát hành, chưa có PIN");
            return;
        }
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
            return read(model, session);
        }, found -> {
            model.setPinOpen(true);
            tell(model, found.ledger(), "");
            onOpen.accept(found);
        });
    }

    /** Cần phiên PIN. */
    static Customer read(AppModel model, CardSession session) throws CardOpException {
        Ledger.Opened ledger = model.backend().money().open(session);
        CardHolder holder = model.backend().holders().read(session);
        CardStatus status = session.lastStatus();
        return new Customer(Long.parseUnsignedLong(status.cardId(), 16), holder, ledger,
                model.backend().money().oldBalance(session));
    }

    /** Nói cho người dùng biết đối soát ra gì. Không có gì lạ thì chỉ nói {@code usual}. */
    static void tell(AppModel model, Ledger.Opened ledger, String usual) {
        List<String> parts = new ArrayList<>();
        for (TxRow tx : ledger.settled()) {
            parts.add("Giao dịch dở lần trước (" + tx.type().label() + " " + Money.text(tx.amount()) + "): "
                    + (tx.status() == Status.CONFIRMED ? "thẻ ĐÃ thực hiện, sổ vừa ghi bù."
                    : "thẻ CHƯA thực hiện, đã hủy trong sổ."));
        }
        parts.addAll(ledger.alerts());
        String text = parts.isEmpty() ? usual : String.join(" ", parts);
        if (ledger.alerts().isEmpty()) {
            model.say(text);
        } else {
            model.warn(text);
        }
    }
}
