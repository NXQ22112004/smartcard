package canteen.desktop.ui;

import canteen.desktop.data.CardRow;
import canteen.desktop.data.CardRow.Status;
import canteen.desktop.service.ProfileForm;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Sổ thẻ của trường: tìm thẻ, báo mất. */
public final class CardsView implements Views.Screen {

    private final AppModel model;

    @FXML private TextField search;
    @FXML private TableView<CardRow> table;
    @FXML private Button lost;

    public CardsView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        column("Mã thẻ", 170, row -> Long.toString(row.cardId()));
        column("Mã SV", 100, CardRow::studentId);
        column("Họ tên", 190, CardRow::fullName);
        column("Trạng thái", 130, row -> row.status().label());
        column("Ngày phát hành", 130, row -> row.issuedAt() == null ? "" : row.issuedAt().format(ProfileForm.DATE));
        column("Hạn thẻ", 110, row -> row.expiry().format(ProfileForm.DATE));
        table.setPlaceholder(new Label("Chưa có thẻ nào khớp"));
        table.getSelectionModel().selectedItemProperty().addListener((o, was, now) -> showAction(now));
        showAction(null);
    }

    private void column(String title, double width, Function<CardRow, String> text) {
        TableColumn<CardRow, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(text.apply(cell.getValue())));
        table.getColumns().add(column);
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

    @Override
    public void shown() {
        find();
    }

    @Override
    public void hidden() { }
}
