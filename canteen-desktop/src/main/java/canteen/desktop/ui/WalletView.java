package canteen.desktop.ui;

import canteen.api.WalletEntry;
import canteen.api.WalletState;
import canteen.desktop.data.ReportRepo.DayTotal;
import canteen.desktop.data.TxRow;
import canteen.desktop.service.Money;
import canteen.desktop.service.ProfileForm;
import canteen.desktop.ui.Bars.Bar;
import canteen.desktop.ui.PinGate.Customer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Chủ thẻ tự xem ví: số dư, hạn mức, lịch sử ghi trên thẻ, chi tiêu theo tuần. Không cần nhân viên. */
public final class WalletView implements Views.Screen {

    private static final int WEEKS = 6;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM");

    private static final int BOOK_LINES = 200;

    /** Phần lấy trong CSDL: chi tiêu theo tuần và lịch sử đầy đủ. */
    private record Book(List<DayTotal> weeks, List<TxRow> lines) { }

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
    private List<Line> onCard = List.of();
    private List<Line> inBook = List.of();

    @FXML private PinGate gate;
    @FXML private Node details;
    @FXML private Label balance;
    @FXML private Label spent;
    @FXML private Label limit;
    @FXML private TextField newLimit;
    @FXML private RadioButton fromCard;
    @FXML private TableView<Line> history;
    @FXML private Bars weeks;

    public WalletView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        Tables.text(history, "Ngày", 88, e -> e.day().format(ProfileForm.DATE));
        Tables.text(history, "Loại", 118, Line::type);
        Tables.number(history, "Số tiền", 100, e -> (e.adds() ? "+" : "−") + Money.text(e.amount()));
        Tables.number(history, "Số dư sau", 100, e -> Money.text(e.balance()));
        Tables.number(history, "Số", 44, e -> Integer.toString(e.counter()));
        Tables.whenEmpty(history, "Thẻ chưa có giao dịch nào");
        gate.guard(model, details, this::show, this::clear);
    }

    private void clear() {
        onCard = List.of();
        inBook = List.of();
        for (Label field : new Label[] {balance, spent, limit}) {
            field.setText("");
        }
        fromCard.setSelected(true);
        history.getItems().clear();
        weeks.show(List.of());
        newLimit.clear();
    }

    /** Số liệu trên thẻ hiện ngay; phần trong CSDL đọc sau. */
    private void show(Customer found) {
        showState(found.wallet());
        onCard = found.ledger().history().stream().map(Line::of).toList();
        showHistory();
        model.background(() -> new Book(model.backend().reports().weeklySpending(found.cardId(), LocalDate.now(), WEEKS),
                model.backend().reports().history(found.cardId(), BOOK_LINES)), this::show);
    }

    private void show(Book book) {
        if (!model.pinOpenProperty().get()) {
            return;   // thẻ bị rút trong lúc CSDL đang đọc
        }
        inBook = book.lines().stream().map(Line::of).toList();
        showHistory();
        weeks.show(book.weeks().stream().map(w -> new Bar(w.day().format(SHORT), w.amount(), "Tuần từ "
                + w.day().format(SHORT) + ": " + Money.text(w.amount()))).toList());
    }

    @FXML
    private void showHistory() {
        history.getItems().setAll(fromCard.isSelected() ? onCard : inBook);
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
        gate.enter();
    }

    @Override
    public void hidden() {
        gate.leave();
    }
}
