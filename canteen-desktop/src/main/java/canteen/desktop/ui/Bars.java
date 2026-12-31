package canteen.desktop.ui;

import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Biểu đồ cột đơn giản. Cột cao nhất ghi luôn số, các cột khác rê chuột vào mới hiện.
 * Tự vẽ vì BarChart của JavaFX nặng và khó chỉnh cho hợp màn hình nhỏ.
 */
public final class Bars extends HBox {

    /** @param tip câu hiện khi rê chuột vào */
    record Bar(String label, int value, String tip) { }

    private static final double HEIGHT = 110;

    public Bars() {
        getStyleClass().add("bars");
        setAlignment(Pos.BOTTOM_LEFT);
    }

    void show(List<Bar> bars) {
        getChildren().clear();
        int max = bars.stream().mapToInt(Bar::value).max().orElse(0);
        int every = (int) Math.ceil(bars.size() / 10.0);   // nhiều ngày thì ghi thưa nhãn cho khỏi đè nhau
        boolean marked = false;
        for (int i = 0; i < bars.size(); i++) {
            Bar bar = bars.get(i);
            boolean top = !marked && max > 0 && bar.value() == max;
            marked |= top;
            getChildren().add(column(bar, max, top, i % every == 0));
        }
    }

    private static VBox column(Bar bar, int max, boolean showValue, boolean showLabel) {
        Region mark = new Region();
        mark.getStyleClass().add("bar-mark");
        double height = max == 0 ? 0 : HEIGHT * bar.value() / max;
        mark.setMinHeight(height);
        mark.setMaxHeight(height);
        mark.setMaxWidth(28);
        VBox.setMargin(mark, new Insets(0, 1, 0, 1));
        Label value = label(showValue ? String.format("%,d", bar.value()).replace(',', '.') + "k" : "", "bar-value");
        Region space = new Region();
        VBox.setVgrow(space, Priority.ALWAYS);
        Region base = new Region();
        base.getStyleClass().add("bar-base");
        VBox column = new VBox(space, value, mark, base, label(showLabel ? bar.label() : "", "hint"));
        column.setAlignment(Pos.BOTTOM_CENTER);
        column.setMinHeight(HEIGHT + 46);
        column.setMinWidth(0);
        column.setPrefWidth(56);
        HBox.setHgrow(column, Priority.SOMETIMES);
        Tooltip tip = new Tooltip(bar.tip());
        tip.setShowDelay(Duration.millis(80));
        Tooltip.install(column, tip);
        return column;
    }

    /** Chữ được phép tràn sang hai bên cột hẹp. */
    private static Label label(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().addAll("bar-label", style);
        label.setMinWidth(USE_PREF_SIZE);
        return label;
    }
}
