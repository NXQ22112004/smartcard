package canteen.desktop.ui;

import canteen.api.WalletEntry;
import canteen.api.WalletState;
import canteen.desktop.data.ReportRepo.DayTotal;
import canteen.desktop.data.TxRow;
import canteen.desktop.service.Ledger;
import canteen.desktop.service.Money;
import canteen.desktop.service.ProfileForm;
import canteen.desktop.ui.Bars.Bar;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Chủ thẻ tự xem ví: số dư, hạn mức, lịch sử ghi trên thẻ, chi tiêu theo tuần. Không cần nhân viên. */
public final class KioskView implements Views.Screen {

    private static final int WEEKS = 6;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM");

    private static final int BOOK_LINES = 200;

    private record Wallet(Ledger.Opened ledger, List<DayTotal> weeks, List<TxRow> book) { }

    /** Một dòng lịch sử, đọc từ thẻ hay từ CSDL đều hiện như nhau. */
    private record Line(LocalDate day, String type, boolean adds, int amount, int balance, int counter) {
        static Line of(WalletEntry e) {
            return new Line(e.day(), e.topUp() ? "Nạp tiền" : "Thanh toán", e.topUp(), e.amount(), e.balance(), e.counter());
        }

        static Line of(TxRow t) {
            return new Line(t.day(), t.type().label(), t.type().addsMoney(), t.amount(), t.balance(), t.counter());
        }
    }

    private final AppModel model;
    private Wallet wallet;

    @FXML private Label ask;
    @FXML private Node content;
    @FXML private Label balance;
    @FXML private Label spent;
    @FXML private Label limit;
    @FXML private TextField newLimit;
    @FXML private Button lower;
    @FXML private RadioButton fromCard;
    @FXML private TableView<Line> history;
    @FXML private Bars weeks;

    public KioskView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        ask.managedProperty().bind(ask.visibleProperty());
        ask.visibleProperty().bind(content.visibleProperty().not());
        content.setVisible(false);
        Tables.text(history, "Ngày", 88, e -> e.day().format(ProfileForm.DATE));
        Tables.text(history, "Loại", 118, Line::type);
        Tables.number(history, "Số tiền", 100, e -> (e.adds() ? "+" : "−") + Money.text(e.amount()));
        Tables.number(history, "Số dư sau", 100, e -> Money.text(e.balance()));
        Tables.number(history, "Số", 44, e -> Integer.toString(e.counter()));
        Tables.whenEmpty(history, "Thẻ chưa có giao dịch nào");
        model.pinOpenProperty().addListener((o, was, open) -> {
            if (!open) {
                clear();
            }
        });
    }

    private void clear() {
        content.setVisible(false);
        wallet = null;
        fromCard.setSelected(true);
        history.getItems().clear();
        weeks.show(List.of());
        newLimit.clear();
    }

    private void show(Wallet found) {
        showState(found.ledger().wallet());
        wallet = found;
        showHistory();
        weeks.show(found.weeks().stream().map(w -> new Bar(w.day().format(SHORT), w.amount(), "Tuần từ "
                + w.day().format(SHORT) + ": " + Money.text(w.amount()))).toList());
        content.setVisible(true);
        PinGate.tell(model, found.ledger(), "");
    }

    @FXML
    private void showHistory() {
        history.getItems().setAll(fromCard.isSelected() ? wallet.ledger().history().stream().map(Line::of).toList()
                : wallet.book().stream().map(Line::of).toList());
    }

    private void showState(WalletState wallet) {
        balance.setText(Money.text(wallet.balance()));
        spent.setText(Money.text(wallet.spentOn(LocalDate.now())));
        limit.setText(Money.text(wallet.limit()));
    }

    @FXML
    private void lowerLimit() {
        int money;
        try {
            money = Money.parse(newLimit.getText());
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        model.onCard(session -> model.backend().money().lowerLimit(session, money), now -> {
            newLimit.clear();
            showState(now);
            model.say("Hạn mức mới: " + Money.text(now.limit()) + " mỗi ngày. Muốn nâng lên lại phải đến phòng quản lý.");
        });
    }

    @Override
    public void shown() {
        if (model.pinOpenProperty().get()) {
            model.onCard(session -> {
                Ledger.Opened ledger = model.backend().money().open(session);
                long cardId = Long.parseUnsignedLong(session.lastStatus().cardId(), 16);
                return new Wallet(ledger, model.backend().reports().weeklySpending(cardId, LocalDate.now(), WEEKS),
                        model.backend().reports().history(cardId, BOOK_LINES));
            }, this::show);
        }
    }

    @Override
    public void hidden() {
        clear();
    }
}
