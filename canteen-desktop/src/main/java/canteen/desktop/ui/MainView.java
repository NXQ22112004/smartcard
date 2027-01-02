package canteen.desktop.ui;

import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StaffRepo.Staff;
import canteen.desktop.service.Verdict;
import canteen.link.PcscCardService;
import canteen.link.SimCardService;
import canteen.link.SimCardService.TrayCard;
import java.util.List;
import java.util.Locale;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Khung chính: đầu đọc và khay thẻ ở trên, menu bên trái, màn hình ở giữa, nhật ký APDU ở dưới. */
public final class MainView {

    private static final String CARD_HOST = "Thẻ ảo (card-host)";
    private static final int LOG_MAX = 60_000;

    private final AppModel model;
    private final Views.Cache screens;
    private Node current;

    @FXML private ComboBox<String> readers;
    @FXML private HBox trayBox;
    @FXML private ComboBox<String> cards;
    @FXML private Label state;
    @FXML private Label detail;
    @FXML private Label verdict;
    @FXML private Label pinBadge;
    @FXML private Label database;
    @FXML private ProgressIndicator progress;
    @FXML private Label notice;
    @FXML private StackPane content;
    @FXML private ToggleGroup nav;
    @FXML private VBox adminNav;
    @FXML private VBox cashierNav;
    @FXML private ToggleButton loginItem;
    @FXML private ToggleButton issueItem;
    @FXML private ToggleButton posItem;
    @FXML private Label who;
    @FXML private Button logoutButton;
    @FXML private SplitPane split;
    @FXML private TextArea log;
    @FXML private CheckBox fullLog;

    public MainView(AppModel model) {
        this.model = model;
        this.screens = new Views.Cache(model);
    }

    @FXML
    private void initialize() {
        readers.setItems(FXCollections.observableArrayList(CARD_HOST));
        readers.setValue(CARD_HOST);
        readers.setOnShowing(e -> listReaders());
        trayBox.visibleProperty().bind(model.trayProperty().isNotNull());
        trayBox.managedProperty().bind(trayBox.visibleProperty());

        model.statusProperty().addListener((o, was, now) -> showStatus(now));
        showStatus(null);
        model.verdictProperty().addListener((o, was, now) -> showVerdict(now));
        showVerdict(null);
        database.textProperty().bind(model.databaseProperty());
        model.trayChangedProperty().addListener((o, was, now) -> fill(now.tray(), now.name()));
        pinBadge.visibleProperty().bind(model.pinOpenProperty());
        for (Label badge : List.of(verdict, pinBadge)) {
            badge.managedProperty().bind(badge.visibleProperty());
        }
        progress.visibleProperty().bind(model.busyProperty());
        content.mouseTransparentProperty().bind(model.busyProperty());   // chặn bấm hai lần khi thẻ đang chạy
        model.noticeProperty().addListener((o, was, now) -> showNotice(now));
        showNotice(model.noticeProperty().get());
        model.desk().log().addListener(line -> Platform.runLater(() -> append(line)));

        // Màn hình thấp thì nhật ký nhường chỗ cho phần làm việc, nhưng không bao giờ mất hẳn
        split.heightProperty().addListener((o, was, now) ->
                split.setDividerPositions(1 - Math.max(120, Math.min(200, now.doubleValue() - 500)) / now.doubleValue()));

        // Không cho bỏ chọn mục đang mở
        nav.selectedToggleProperty().addListener((o, was, now) -> {
            if (now == null) {
                was.setSelected(true);
            }
        });
        model.openBackend();   // xếp hàng trước, để màn đầu tiên đọc được danh sách sinh viên
        model.staffProperty().addListener((o, was, now) -> staffChanged(now));
        for (Node item : List.of(adminNav, cashierNav, loginItem, who, logoutButton)) {
            item.managedProperty().bind(item.visibleProperty());
        }
        staffChanged(null);
        connect();
    }

    /** Ai thấy mục nào. Giấu mục chỉ cho gọn: dịch vụ bên dưới tự kiểm quyền lần nữa. */
    private void staffChanged(Staff staff) {
        adminNav.setVisible(staff != null && staff.role() == Role.ADMIN);
        cashierNav.setVisible(staff != null);
        loginItem.setVisible(staff == null);
        who.setVisible(staff != null);
        logoutButton.setVisible(staff != null);
        who.setText(staff == null ? "" : staff.username() + " · " + staff.role().label());
        ToggleButton first = staff == null ? loginItem : staff.role() == Role.ADMIN ? issueItem : posItem;
        first.setSelected(true);
        open(first);
    }

    @FXML
    private void logout() {
        model.logout();
    }

    // ---- Menu ----

    @FXML
    private void open(ActionEvent event) {
        open((ToggleButton) event.getSource());
    }

    private void open(ToggleButton item) {
        Node next = screens.get((String) item.getUserData());
        if (next == current) {
            return;
        }
        if (current != null && current.getUserData() instanceof Views.Screen screen) {
            screen.hidden();
        }
        model.quiet();
        current = next;
        content.getChildren().setAll(next);
        if (next.getUserData() instanceof Views.Screen screen) {
            screen.shown();
        }
    }

    // ---- Đầu đọc và khay thẻ ảo ----

    private void listReaders() {
        String chosen = readers.getValue();
        readers.getItems().setAll(CARD_HOST);
        readers.getItems().addAll(PcscCardService.readers());
        readers.setValue(readers.getItems().contains(chosen) ? chosen : CARD_HOST);
    }

    @FXML
    private void connect() {
        model.openBackend();
        if (readers.getValue().equals(CARD_HOST)) {
            model.useCardHost(list -> {
                fill(list, null);
                if (model.backendReady()) {   // CSDL lỗi thì để nguyên câu báo lỗi cho người dùng đọc
                    model.say("Đã nối với card-host. Chọn một thẻ rồi bấm Cắm thẻ.");
                }
            });
        } else {
            model.useReader(readers.getValue());
        }
    }

    @FXML
    private void insert() {
        String name = cards.getValue();
        SimCardService tray = model.trayProperty().get();
        if (name != null) {
            model.changeTray(() -> {
                tray.eject();
                tray.insert(name);
                return model.desk().connect();
            }, "Đã cắm thẻ " + name);
        }
    }

    @FXML
    private void eject() {
        SimCardService tray = model.trayProperty().get();
        model.changeTray(() -> {
            tray.eject();
            return null;
        }, "Đã rút thẻ. Mọi thứ trong RAM của thẻ, kể cả phiên PIN, đã mất.");
    }

    @FXML
    private void createCard() {
        model.addBlankCard();
    }

    private void fill(List<TrayCard> list, String select) {
        String keep = select != null ? select : cards.getValue();
        cards.getItems().setAll(list.stream().map(TrayCard::name).toList());
        if (cards.getItems().contains(keep)) {
            cards.setValue(keep);
        } else if (!cards.getItems().isEmpty()) {
            cards.setValue(cards.getItems().get(0));
        }
    }

    // ---- Thanh trạng thái ----

    private void showStatus(CardStatus status) {
        state.getStyleClass().removeIf(c -> c.startsWith("state-"));
        if (status == null) {
            state.setText("Chưa có thẻ");
            state.getStyleClass().add("state-none");
            detail.setText("");
            return;
        }
        state.setText(status.state().label());
        state.getStyleClass().add("state-" + status.state().name().toLowerCase(Locale.ROOT));
        detail.setText(status.state() == CardState.BLANK ? "Sẵn sàng phát hành"
                : "Mã thẻ " + status.number()
                + "   ·   PIN còn " + status.pinTries() + " lượt   ·   PUK còn " + status.pukTries() + " lượt");
    }

    /** Thẻ trắng, thẻ vô hiệu thì nhãn trạng thái đã nói đủ. */
    private void showVerdict(Verdict result) {
        boolean shown = result != null && result.kind() != Verdict.Kind.BLANK && result.kind() != Verdict.Kind.TERMINATED;
        verdict.setVisible(shown);
        if (shown) {
            verdict.setText(result.kind().label());
            verdict.getStyleClass().setAll("label", "state", result.kind() == Verdict.Kind.GENUINE ? "verdict-good"
                    : result.kind().usable() ? "verdict-warn" : "verdict-bad");
        }
    }

    private void showNotice(AppModel.Notice message) {
        notice.setText(message.text());
        notice.setVisible(!message.text().isEmpty());
        notice.getStyleClass().setAll("notice", message.error() ? "notice-error" : "notice-ok");
    }

    // ---- Nhật ký APDU ----

    private void append(String line) {
        if (log.getLength() > LOG_MAX) {
            log.deleteText(0, LOG_MAX / 2);
        }
        log.appendText((fullLog.isSelected() ? line : LogText.shorten(line)) + "\n");
    }

    @FXML
    private void clearLog() {
        log.clear();
    }
}
