package canteen.desktop.ui;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import javafx.print.PrinterJob;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Tờ hóa đơn hoặc biên nhận: hiện trên màn hình thế nào thì in ra thế ấy. */
public final class Slip extends VBox {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    public Slip() {
        getStyleClass().add("slip");
    }

    void start(String title, LocalDateTime at) {
        Label head = new Label(title);
        head.getStyleClass().add("subtitle");
        getChildren().setAll(head, new Label(at.format(TIME)));
    }

    void row(String left, String right) {
        line(left, right);
    }

    void total(String left, String right) {
        line(left, right).getStyleClass().add("slip-total");
    }

    void note(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("hint");
        getChildren().add(label);
    }

    private HBox line(String left, String right) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        Label value = new Label(right);
        value.setMinWidth(USE_PREF_SIZE);
        HBox line = new HBox(8, new Label(left), gap, value);
        getChildren().add(line);
        return line;
    }

    void clear() {
        getChildren().clear();
    }

    void print(AppModel model) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            model.warn("Máy này chưa cài máy in nào");
        } else if (job.showPrintDialog(getScene().getWindow()) && job.printPage(this)) {
            job.endJob();
            model.say("Đã gửi sang máy in");
        }
    }
}
