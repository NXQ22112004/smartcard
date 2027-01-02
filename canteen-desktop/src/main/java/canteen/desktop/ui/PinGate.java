package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.api.CardState;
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
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/**
 * Chỗ nhập PIN duy nhất của phần mềm, đặt vào mọi màn cần chủ thẻ đồng ý.
 * Đúng PIN là đối soát thẻ với sổ, mở ví và đọc hồ sơ luôn, rồi trao kết quả cho màn đó.
 */
public final class PinGate extends VBox {

    /** Chủ thẻ vừa nhập đúng PIN. {@code oldBalance}: tiền còn ở thẻ cũ, chưa chuyển sang thẻ này. */
    record Customer(long cardId, CardHolder holder, Ledger.Opened ledger, int oldBalance) {
        WalletState wallet() {
            return ledger.wallet();
        }

        /** null nếu thẻ không có ảnh. */
        Image photo() {
            return holder.photo().length == 0 ? null : new Image(new ByteArrayInputStream(holder.photo()));
        }
    }

    private final PinField pin = new PinField();
    private final PinPad pad = new PinPad();
    private final Label title = new Label("Mời chủ thẻ nhập PIN");
    private final HBox actions = new HBox(8);
    private String greeting = "";
    private AppModel model;
    private Consumer<Customer> onOpen;
    /** Phần màn hình chỉ hiện khi phiên PIN đang mở; null nếu màn đó lần nào cũng hỏi PIN. */
    private Node secret;
    private Runnable clear;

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

    // ---- Hai cách dùng ----

    /** Lần nào cũng hỏi PIN, kể cả khi phiên đang mở. Dành cho Bán hàng: người đứng trước quầy có thể đã đổi. */
    void askAlways(AppModel owner, Consumer<Customer> next) {
        model = owner;
        onOpen = next;
    }

    /**
     * Che {@code content} cho đến khi có phiên PIN; phiên đóng vì bất cứ lý do gì thì xóa và che lại.
     * Phiên đang mở sẵn từ màn khác thì dùng luôn, không hỏi lại.
     */
    void guard(AppModel owner, Node content, Consumer<Customer> next, Runnable wipe) {
        askAlways(owner, next);
        secret = content;
        clear = wipe;
        for (Node box : new Node[] {this, secret}) {
            box.managedProperty().bind(box.visibleProperty());
        }
        model.pinOpenProperty().addListener((o, was, open) -> {
            if (!open) {
                cover();
            }
        });
        cover();
    }

    /** Gọi khi màn hình mở ra. */
    void enter() {
        reset();
        if (secret != null && model.pinOpenProperty().get()) {
            model.onCard(session -> read(model, session), found -> reveal(found, ""));
        }
    }

    /** Gọi khi rời màn hình. */
    void leave() {
        reset();
        if (secret != null) {
            cover();
        }
    }

    void reset() {
        pad.reset();
    }

    void setTitle(String text) {
        title.setText(text);
    }

    /** Câu hiện ra khi vừa nhập đúng PIN mà đối soát không có gì lạ. */
    void setGreeting(String text) {
        greeting = text;
    }

    /** Thêm một nút bên cạnh nút xác nhận. */
    void addAction(Button button) {
        actions.getChildren().add(button);
    }

    // ---- Bên trong ----

    private void cover() {
        clear.run();
        secret.setVisible(false);
        setVisible(true);
    }

    private void reveal(Customer found, String usual) {
        tell(found.ledger(), usual);
        if (secret != null) {
            setVisible(false);
            secret.setVisible(true);
        }
        onOpen.accept(found);
    }

    private void verify() {
        char[] typed;
        try {
            typed = pin.value("PIN");
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        pad.reset();
        model.onCard(session -> {
            if (session.status().state() == CardState.BLANK) {
                throw new IllegalArgumentException("Thẻ đang cắm chưa phát hành, chưa có PIN");
            }
            new PinService(session).verify(typed);
            return read(model, session);
        }, found -> {
            model.setPinOpen(true);
            reveal(found, greeting);
        }, error -> pin.requestFocus());
    }

    /** Cần phiên PIN. */
    private static Customer read(AppModel model, CardSession session) throws CardOpException {
        Ledger.Opened ledger = model.backend().money().open(session);
        CardHolder holder = model.backend().holders().read(session);
        return new Customer(session.lastStatus().number(), holder, ledger, model.backend().money().oldBalance(session));
    }

    /** Nói cho người dùng biết đối soát ra gì. Không có gì lạ thì chỉ nói {@code usual}. */
    private void tell(Ledger.Opened ledger, String usual) {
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
