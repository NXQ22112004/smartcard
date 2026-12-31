package canteen.desktop.ui;

import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.ReportRepo.CashierTotal;
import canteen.desktop.data.ReportRepo.ItemTotal;
import canteen.desktop.service.Money;
import canteen.desktop.service.ProfileForm;
import canteen.desktop.service.ReportService.Report;
import canteen.desktop.ui.Bars.Bar;
import java.io.File;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

/** Báo cáo doanh thu, món bán chạy, ca thu ngân và nhật ký hệ thống. */
public final class ReportView implements Views.Screen {

    private static final int LOG_LINES = 100;
    private static final int DAYS_MAX = 92;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss dd/MM");

    private record Found(Report report, List<AuditRepo.Entry> log) { }

    private final AppModel model;
    private Report report;

    @FXML private DatePicker from;
    @FXML private DatePicker to;
    @FXML private Button export;
    @FXML private Label revenue;
    @FXML private Label payments;
    @FXML private Label topUps;
    @FXML private Label alerts;
    @FXML private Bars days;
    @FXML private TableView<ItemTotal> items;
    @FXML private TableView<CashierTotal> cashiers;
    @FXML private TableView<AuditRepo.Entry> log;

    public ReportView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        for (DatePicker picker : List.of(from, to)) {
            picker.setConverter(new Dates());
        }
        Tables.text(items, "Món", 160, ItemTotal::name);
        Tables.number(items, "Số lượng", 80, i -> Integer.toString(i.qty()));
        Tables.number(items, "Tiền", 110, i -> Money.text(i.amount()));
        Tables.whenEmpty(items, "Chưa bán món nào");
        Tables.text(cashiers, "Ngày", 100, c -> c.day().format(ProfileForm.DATE));
        Tables.text(cashiers, "Thu ngân", 130, CashierTotal::cashier);
        Tables.number(cashiers, "Hóa đơn", 80, c -> Integer.toString(c.orders()));
        Tables.number(cashiers, "Tiền", 110, c -> Money.text(c.amount()));
        Tables.whenEmpty(cashiers, "Chưa có hóa đơn");
        Tables.text(log, "Lúc", 120, e -> e.at().format(TIME));
        Tables.text(log, "Việc", 120, e -> e.action().label());
        Tables.text(log, "Nhân viên", 100, e -> e.staff() == null ? "" : e.staff());
        Tables.text(log, "Mã thẻ", 150, e -> e.cardId() == null ? "" : e.cardId().toString());
        Tables.text(log, "Chi tiết", 395, AuditRepo.Entry::detail);
        log.setRowFactory(table -> new TableRow<>() {
            @Override
            protected void updateItem(AuditRepo.Entry entry, boolean empty) {
                super.updateItem(entry, empty);
                getStyleClass().remove("alert-row");
                if (!empty && entry.action().isAlert()) {
                    getStyleClass().add("alert-row");
                }
            }
        });
        lastDays(7);
    }

    private void lastDays(int count) {
        to.setValue(LocalDate.now());
        from.setValue(LocalDate.now().minusDays(count - 1L));
    }

    @FXML
    private void today() {
        lastDays(1);
        load();
    }

    @FXML
    private void week() {
        lastDays(7);
        load();
    }

    @FXML
    private void month() {
        lastDays(30);
        load();
    }

    @FXML
    private void load() {
        LocalDate first = from.getValue();
        LocalDate last = to.getValue();
        if (first == null || last == null || first.isAfter(last) || first.plusDays(DAYS_MAX).isBefore(last)) {
            model.warn("Chọn khoảng ngày hợp lệ, tối đa " + DAYS_MAX + " ngày");
            return;
        }
        model.background(() -> new Found(model.backend().reports().report(first, last),
                model.backend().reports().auditLog(LOG_LINES)), this::show);
    }

    private void show(Found found) {
        report = found.report();
        revenue.setText(Money.text(report.summary().revenue()));
        payments.setText(Integer.toString(report.summary().payments()));
        topUps.setText(Money.text(report.summary().topUps()));
        alerts.setText(Integer.toString(report.summary().alerts()));
        alerts.getStyleClass().remove("bad-number");
        if (report.summary().alerts() > 0) {
            alerts.getStyleClass().add("bad-number");
        }
        days.show(report.days().stream().map(d -> new Bar(d.day().format(SHORT), d.amount(),
                d.day().format(ProfileForm.DATE) + ": " + Money.text(d.amount()))).toList());
        items.getItems().setAll(report.items());
        cashiers.getItems().setAll(report.cashiers());
        log.getItems().setAll(found.log());
        export.setDisable(false);
    }

    @FXML
    private void export() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Lưu báo cáo");
        chooser.setInitialFileName("bao-cao-" + report.from() + "-den-" + report.to() + ".xlsx");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File file = chooser.showSaveDialog(export.getScene().getWindow());
        if (file != null) {
            exportTo(file);
        }
    }

    void exportTo(File file) {
        Report shown = report;
        model.background(() -> {
            model.backend().reports().export(shown, file.toPath());
            return null;
        }, done -> model.say("Đã xuất báo cáo ra " + file.getName()));
    }

    @Override
    public void shown() {
        export.setDisable(true);
        load();
    }

    @Override
    public void hidden() { }

    private static final class Dates extends StringConverter<LocalDate> {
        @Override
        public String toString(LocalDate day) {
            return day == null ? "" : day.format(ProfileForm.DATE);
        }

        @Override
        public LocalDate fromString(String text) {
            try {
                return text.isBlank() ? null : LocalDate.parse(text.strip(), ProfileForm.DATE);
            } catch (DateTimeException e) {
                return null;   // gõ sai thì để trống, bấm Xem sẽ báo
            }
        }
    }
}
