package canteen.desktop.ui;

import canteen.api.Receipt;
import canteen.api.WalletState;
import canteen.desktop.service.CardDesk;
import canteen.desktop.service.Money;
import canteen.desktop.service.MoneyService.Done;
import canteen.desktop.ui.PinGate.Customer;
import java.time.LocalDateTime;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/** Phòng quản lý nạp tiền, chuyển số dư từ thẻ cũ, đặt hạn mức. Lệnh nào cũng phải có chữ ký của trường. */
public final class TopUpView implements Views.Screen {

    private final AppModel model;

    @FXML private PinGate gate;
    @FXML private Node form;
    @FXML private Label owner;
    @FXML private Label balance;
    @FXML private Node oldBox;
    @FXML private Label oldBalance;
    @FXML private TextField amount;
    @FXML private TextField limit;
    @FXML private Node receiptBox;
    @FXML private Slip receipt;

    public TopUpView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        gate.use(model, this::show);
        for (Node box : new Node[] {gate, form, oldBox, receiptBox}) {
            box.managedProperty().bind(box.visibleProperty());
        }
        model.pinOpenProperty().addListener((o, was, open) -> {
            if (!open) {
                askPin();
            }
        });
        receiptBox.setVisible(false);
        askPin();
    }

    private void askPin() {
        form.setVisible(false);
        gate.setVisible(true);
    }

    private void show(Customer found) {
        gate.setVisible(false);
        form.setVisible(true);
        receiptBox.setVisible(false);
        owner.setText(found.holder().profile().fullName() + " · " + found.holder().profile().studentId());
        balance.setText("Số dư hiện tại: " + Money.text(found.wallet().balance()));
        oldBox.setVisible(found.oldBalance() > 0);
        oldBalance.setText("Thẻ cũ của người này còn " + Money.text(found.oldBalance()) + " chưa chuyển sang.");
        amount.setText("");
        limit.setText(plain(found.wallet().limit()));
        amount.requestFocus();
    }

    /** "200.000", không kèm chữ đ, để đặt vào ô nhập. */
    private static String plain(int thousands) {
        return Money.text(thousands).replace(" đ", "");
    }

    @FXML
    private void quick(ActionEvent event) {
        amount.setText(((Button) event.getSource()).getText());
    }

    @FXML
    private void topUp() {
        int money = read(amount);
        if (money > 0) {
            send(session -> model.backend().money().topUp(session, money), "Biên nhận nạp tiền", "Nạp");
        }
    }

    @FXML
    private void transfer() {
        send(session -> model.backend().money().transferOldBalance(session), "Biên nhận chuyển số dư", "Chuyển từ thẻ cũ");
    }

    private void send(CardDesk.Step<Done> step, String title, String what) {
        model.onCard(step, done -> {
            Receipt r = done.receipt();
            receipt.start(title, LocalDateTime.now());
            receipt.row("Chủ thẻ", owner.getText());
            receipt.total(what, Money.text(r.amount()));
            receipt.row("Số dư mới", Money.text(r.balance()));
            receipt.row("Giao dịch số", Integer.toString(r.counter()));
            receipt.note("Thẻ đã kiểm chữ ký của trường, cộng tiền rồi ký lại biên nhận này. Chữ ký hợp lệ.");
            receiptBox.setVisible(true);
            model.setPinOpen(false);
            if (done.booked()) {
                model.say("Đã cộng " + Money.text(r.amount()) + " vào thẻ. Thẻ tự đóng phiên PIN.");
            } else {
                model.warn("Thẻ đã cộng tiền nhưng CSDL đang lỗi. Biên nhận đã cất tạm, CSDL chạy lại là tự ghi vào sổ.");
            }
        });
    }

    @FXML
    private void saveLimit() {
        int money = read(limit);
        if (money >= 0) {
            model.onCard(session -> model.backend().money().setLimit(session, money), now -> {
                limit.setText(plain(now.limit()));
                model.say("Hạn mức mới: " + Money.text(now.limit()) + " mỗi ngày. Số đã chi hôm nay tính lại từ 0.");
            });
        }
    }

    /** @return âm nếu gõ sai, đã báo lỗi */
    private int read(TextField field) {
        try {
            int money = Money.parse(field.getText());
            if (money > WalletState.MAX || money == 0 && field == amount) {
                throw new IllegalArgumentException("Số tiền phải từ 1.000 đ đến " + Money.text(WalletState.MAX));
            }
            return money;
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return -1;
        }
    }

    @FXML
    private void printReceipt() {
        receipt.print(model);
    }

    /** Chủ thẻ vừa nhập PIN ở màn khác thì khỏi nhập lại. */
    @Override
    public void shown() {
        gate.reset();
        if (model.pinOpenProperty().get()) {
            model.onCard(session -> PinGate.read(model, session), found -> {
                PinGate.tell(model, found.ledger(), "");
                show(found);
            });
        }
    }

    @Override
    public void hidden() {
        gate.reset();
        askPin();
        receiptBox.setVisible(false);
        receipt.clear();
    }
}
