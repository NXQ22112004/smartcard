package canteen.desktop.ui;

import canteen.desktop.data.CardRow;
import canteen.desktop.data.CardRow.Status;
import canteen.desktop.service.Money;
import canteen.desktop.service.ProfileForm;
import canteen.desktop.service.Verdict;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Sổ thẻ của trường: tìm thẻ, báo mất, vô hiệu thẻ đang cắm. */
public final class CardsView implements Views.Screen {

    private final AppModel model;

    @FXML private TextField search;
    @FXML private TableView<CardRow> table;
    @FXML private Button lost;
    @FXML private Button terminate;
    @FXML private Label terminateHint;
    /** Việc không làm lại được nên phải bấm hai lần. */
    private boolean armed;

    public CardsView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        Tables.text(table, "Mã thẻ", 160, row -> Long.toString(row.cardId()));
        Tables.text(table, "Mã SV", 95, CardRow::studentId);
        Tables.text(table, "Họ tên", 180, CardRow::fullName);
        Tables.text(table, "Trạng thái", 135, row -> row.status().label());
        Tables.number(table, "Số dư trong sổ", 120, row -> Money.text(row.lastBalance()));
        Tables.text(table, "Phát hành", 100, row -> row.issuedAt() == null ? "" : row.issuedAt().format(ProfileForm.DATE));
        Tables.text(table, "Hạn thẻ", 100, row -> row.expiry().format(ProfileForm.DATE));
        Tables.whenEmpty(table, "Chưa có thẻ nào khớp");
        model.verdictProperty().addListener((o, was, now) -> arm(false));
        arm(false);
        table.getSelectionModel().selectedItemProperty().addListener((o, was, now) -> showAction(now));
        showAction(null);
    }

    private void showAction(CardRow row) {
        lost.setText(row != null && row.status() == Status.LOST ? "Đã tìm thấy" : "Báo mất");
        lost.setDisable(row == null || row.status() != Status.ACTIVE && row.status() != Status.LOST);
    }

    @FXML
    private void find() {
        String text = search.getText();
        CardRow chosen = table.getSelectionModel().getSelectedItem();
        model.background(() -> model.backend().cards().search(text), found -> {
            table.getItems().setAll(found);
            // Giữ dòng đang chọn, để bấm nhầm Báo mất thì hoàn lại được ngay
            found.stream().filter(row -> chosen != null && row.cardId() == chosen.cardId()).findFirst()
                    .ifPresent(table.getSelectionModel()::select);
        });
    }

    @FXML
    private void toggleLost() {
        CardRow row = table.getSelectionModel().getSelectedItem();
        boolean report = row.status() == Status.ACTIVE;
        model.background(() -> {
            model.backend().setLost(row.cardId(), report);
            return null;
        }, done -> {
            find();
            model.recheckCard(row.cardId(), report ? "Đã báo mất thẻ của " + row.fullName() + ". Cắm thẻ này vào đâu cũng bị chặn."
                    : "Đã bỏ báo mất cho thẻ của " + row.fullName());
        });
    }

    // ---- Vô hiệu thẻ đang cắm ----

    private void arm(boolean on) {
        Verdict verdict = model.verdictProperty().get();
        boolean genuine = verdict != null && verdict.kind().provenGenuine();
        armed = on && genuine;
        terminate.setDisable(!genuine);
        terminate.setText(armed ? "Bấm lần nữa để vô hiệu" : "Vô hiệu thẻ đang cắm");
        terminateHint.setText(armed ? "Không có cách nào làm thẻ này sống lại. Số dư còn lại chuyển sang thẻ mới khi cấp lại."
                : genuine ? "Dùng khi thu hồi thẻ hỏng, thẻ cũ. Thẻ không nhận lệnh nào nữa, vĩnh viễn."
                : "Cắm thẻ cần thu hồi vào đầu đọc.");
    }

    @FXML
    private void terminate() {
        if (!armed) {
            arm(true);
            return;
        }
        arm(false);
        model.background(() -> {
            model.backend().terminate(model.desk());
            return model.desk().connect();
        }, found -> {
            find();
            model.showCard(found, "Thẻ đã bị vô hiệu vĩnh viễn");
        });
    }

    @Override
    public void shown() {
        find();
        arm(false);
    }

    @Override
    public void hidden() {
        arm(false);
    }
}
