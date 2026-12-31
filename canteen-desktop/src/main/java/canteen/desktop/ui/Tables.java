package canteen.desktop.ui;

import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/** Dựng cột cho các bảng. */
final class Tables {

    private Tables() { }

    static <T> void text(TableView<T> table, String title, double width, Function<T, String> value) {
        column(table, title, width, value, Pos.CENTER_LEFT);
    }

    /** Cột số tiền, số lượng: canh phải cho dễ so. */
    static <T> void number(TableView<T> table, String title, double width, Function<T, String> value) {
        column(table, title, width, value, Pos.CENTER_RIGHT);
    }

    private static <T> void column(TableView<T> table, String title, double width, Function<T, String> value, Pos align) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setStyle("-fx-alignment: " + align.name().replace('_', '-') + ";");
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }

    static void whenEmpty(TableView<?> table, String text) {
        table.setPlaceholder(new Label(text));
    }
}
