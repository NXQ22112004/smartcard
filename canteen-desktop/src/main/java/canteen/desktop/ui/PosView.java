package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.desktop.data.MenuRepo.MenuItem;
import canteen.desktop.data.OrderRepo.Line;
import canteen.desktop.data.TxRow;
import canteen.desktop.data.TxRow.Status;
import canteen.desktop.data.TxRow.Type;
import canteen.desktop.service.Money;
import canteen.desktop.service.MoneyService.Done;
import canteen.desktop.ui.PinGate.Customer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.TilePane;
import javafx.scene.layout.VBox;

/** Bán hàng: chọn món, chủ thẻ nhập PIN, thu ngân nhìn ảnh rồi trừ tiền, in hóa đơn. */
public final class PosView implements Views.Screen {

    private enum Step { CART, PIN, CONFIRM, DONE }

    /** Đơn bị mất kết nối đúng lúc trừ tiền: chưa biết thẻ đã trừ hay chưa. */
    private record Unsure(long cardId, String owner, int total) { }

    private final AppModel model;
    private final Map<Integer, Line> cart = new LinkedHashMap<>();
    private Step step = Step.CART;
    private Customer customer;
    private Unsure unsure;
    private final Button leave = new Button();

    @FXML private VBox dishes;
    @FXML private Node cartPane;
    @FXML private Node pinPane;
    @FXML private Node confirmPane;
    @FXML private Node donePane;
    @FXML private VBox lines;
    @FXML private Label total;
    @FXML private Button checkout;
    @FXML private PinGate gate;
    @FXML private ImageView photo;
    @FXML private Label owner;
    @FXML private Label ownerInfo;
    @FXML private Label balance;
    @FXML private Label warning;
    @FXML private Button pay;
    @FXML private Slip invoice;

    public PosView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        gate.askAlways(model, this::opened);
        gate.addAction(leave);
        leave.setId("leavePin");
        leave.setOnAction(e -> backToCart());
        warning.managedProperty().bind(warning.visibleProperty());
        // Rút thẻ giữa chừng: người sau cắm thẻ khác vào không được thừa hưởng phiên của người trước
        model.pinOpenProperty().addListener((o, was, open) -> {
            if (!open && step == Step.CONFIRM) {
                go(Step.PIN);
            }
        });
        showCart();
        go(Step.CART);
    }

    private void go(Step next) {
        step = next;
        List<Node> panes = List.of(cartPane, pinPane, confirmPane, donePane);
        for (int i = 0; i < panes.size(); i++) {
            panes.get(i).setVisible(i == step.ordinal());
        }
        dishes.setDisable(step != Step.CART);
        if (step != Step.CONFIRM) {
            customer = null;
            photo.setImage(null);
        }
        if (step == Step.PIN) {
            gate.setTitle("Trả " + Money.text(sum()) + ", mời nhập PIN");
            leave.setText(unsure == null ? "Quay lại" : "Bỏ đơn này");
            gate.reset();
        }
    }

    // ---- Thực đơn và giỏ hàng ----

    private void showMenu(List<MenuItem> menu) {
        dishes.getChildren().clear();
        Map<String, List<MenuItem>> groups = menu.stream().sorted(Comparator.comparingInt(MenuItem::id))
                .collect(Collectors.groupingBy(MenuItem::category, LinkedHashMap::new, Collectors.toList()));
        groups.forEach((category, items) -> {
            Label title = new Label(category);
            title.getStyleClass().add("subtitle");
            TilePane tiles = new TilePane(10, 10);
            tiles.setPrefColumns(4);
            items.forEach(item -> tiles.getChildren().add(tile(item)));
            dishes.getChildren().addAll(title, tiles);
        });
    }

    private Button tile(MenuItem item) {
        Button button = new Button(item.name() + "\n" + (item.available() ? Money.text(item.price()) : "Tạm hết"));
        button.getStyleClass().add("dish");
        button.setId("dish" + item.id());
        button.setDisable(!item.available());
        button.setOnAction(e -> change(new Line(item.id(), item.name(), item.price(), 0), 1));
        return button;
    }

    private void change(Line line, int by) {
        Line now = cart.getOrDefault(line.itemId(), line);
        int qty = now.qty() + by;
        if (qty <= 0) {
            cart.remove(line.itemId());
        } else {
            cart.put(line.itemId(), new Line(now.itemId(), now.name(), now.unitPrice(), qty));
        }
        showCart();
    }

    private void showCart() {
        lines.getChildren().clear();
        cart.values().forEach(line -> lines.getChildren().add(row(line)));
        if (cart.isEmpty()) {
            Label empty = new Label("Bấm vào món để thêm");
            empty.getStyleClass().add("hint");
            lines.getChildren().add(empty);
        }
        total.setText("Tổng: " + Money.text(sum()));
        checkout.setDisable(cart.isEmpty());
    }

    private HBox row(Line line) {
        Label name = new Label(line.name());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Label money = new Label(Money.text(line.total()));
        money.setMinWidth(Region.USE_PREF_SIZE);
        HBox row = new HBox(8, name, gap, small("−", line, -1), new Label(Integer.toString(line.qty())),
                small("+", line, 1), money);
        row.getStyleClass().add("cart-row");
        return row;
    }

    private Button small(String text, Line line, int by) {
        Button button = new Button(text);
        button.getStyleClass().add("small");
        button.setOnAction(e -> change(line, by));
        return button;
    }

    private int sum() {
        return cart.values().stream().mapToInt(Line::total).sum();
    }

    // ---- Thanh toán ----

    @FXML
    private void checkout() {
        model.quiet();
        go(Step.PIN);
    }

    @FXML
    private void backToCart() {
        model.quiet();
        unsure = null;   // sổ vẫn giữ giao dịch treo, lần sau thẻ đó cắm vào là tự rõ
        go(Step.CART);
    }

    private void opened(Customer found) {
        if (unsure != null) {
            if (found.cardId() != unsure.cardId()) {
                model.warn("Đây không phải thẻ của " + unsure.owner() + ". Đơn đang dở phải kiểm bằng đúng thẻ đó.");
                gate.reset();
                return;
            }
            TxRow last = found.ledger().settled().stream().filter(t -> t.type() == Type.PAY)
                    .reduce((first, second) -> second).orElse(null);
            unsure = null;
            if (last != null && last.status() == Status.CONFIRMED) {
                recovered(last);
                return;
            }
        }
        confirm(found);
    }

    private void confirm(Customer found) {
        go(Step.CONFIRM);
        customer = found;
        photo.setImage(found.photo());
        owner.setText(found.holder().profile().fullName());
        ownerInfo.setText(found.holder().profile().studentId() + " · " + found.holder().profile().className());
        balance.setText("Số dư " + Money.text(found.wallet().balance()) + "   ·   hôm nay còn được chi "
                + Money.text(found.wallet().payableOn(LocalDate.now())));
        pay.setText("Trừ " + Money.text(sum()));
        String problem = found.wallet().balance() < sum() ? "Không đủ tiền trong ví, thẻ sẽ từ chối."
                : found.wallet().payableOn(LocalDate.now()) < sum() ? "Vượt hạn mức hôm nay, thẻ sẽ từ chối." : "";
        warning.setText(problem);
        warning.setVisible(!problem.isEmpty());
        pay.requestFocus();
    }

    @FXML
    private void pay() {
        List<Line> bought = List.copyOf(cart.values());
        Unsure now = new Unsure(customer.cardId(), customer.holder().profile().fullName(), sum());
        model.onCard(session -> model.backend().money().pay(session, bought), done -> paid(done, bought), error -> {
            if (error instanceof CardOpException e && e.kind() == CardOpException.Kind.DISCONNECTED) {
                unsure = now;
                go(Step.PIN);
                model.warn("Mất kết nối đúng lúc trừ tiền, chưa biết thẻ đã trừ hay chưa. ĐỪNG thu lại: cắm lại đúng thẻ của "
                        + now.owner() + " và nhập PIN, phần mềm sẽ tự kiểm.");
            }
        });
    }

    private void paid(Done done, List<Line> bought) {
        print(bought, done.receipt().balance(), done.receipt().counter(), model.staffProperty().get().username(),
                "Thẻ đã ký biên nhận, chữ ký hợp lệ.");
        if (done.booked()) {
            model.say("Đã thu " + Money.text(done.receipt().amount()) + ". Thẻ tự đóng phiên PIN.");
        } else {
            model.warn("Thẻ đã trừ tiền xong nhưng CSDL đang lỗi. Biên nhận đã cất tạm, CSDL chạy lại là tự ghi vào sổ.");
        }
    }

    /** Lần trước mất kết nối mà thẻ đã trừ rồi: lấy hóa đơn trong sổ ra in, không trừ lần nữa. */
    private void recovered(TxRow tx) {
        model.background(() -> model.backend().orders().ofTransaction(tx.id()), order -> {
            print(order.lines(), tx.balance(), tx.counter(), order.cashier(),
                    "Thẻ đã trừ tiền từ lần trước, xác nhận qua lịch sử ghi trên thẻ.");
            model.say("Thẻ ĐÃ trừ " + Money.text(tx.amount()) + " từ lần trước. Không thu thêm, giao món cho khách.");
        });
    }

    private void print(Collection<Line> bought, int balanceAfter, int counter, String cashier, String proof) {
        invoice.start("Hóa đơn căn tin", LocalDateTime.now());
        for (Line line : bought) {
            invoice.row(line.name() + " × " + line.qty(), Money.text(line.total()));
        }
        invoice.total("Tổng", Money.text(bought.stream().mapToInt(Line::total).sum()));
        invoice.row("Số dư còn lại", Money.text(balanceAfter));
        invoice.row("Giao dịch số", Integer.toString(counter));
        invoice.row("Thu ngân", cashier);
        invoice.note(proof);
        cart.clear();
        showCart();
        go(Step.DONE);   // đổi bước trước, để việc đóng phiên PIN dưới đây không kéo màn hình về bước nhập PIN
        model.setPinOpen(false);
    }

    @FXML
    private void printInvoice() {
        invoice.print(model);
    }

    @FXML
    private void nextCustomer() {
        model.quiet();
        invoice.clear();
        go(Step.CART);
    }

    @Override
    public void shown() {
        model.background(() -> model.backend().menu(), this::showMenu);
        if (step == Step.PIN) {
            gate.reset();
        }
    }

    /** Rời màn hình thì phải nhập PIN lại, nhưng giỏ hàng còn nguyên. */
    @Override
    public void hidden() {
        gate.reset();
        if (step == Step.CONFIRM) {
            go(Step.PIN);
        }
    }
}
