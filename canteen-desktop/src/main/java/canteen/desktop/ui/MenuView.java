package canteen.desktop.ui;

import canteen.desktop.data.MenuRepo.MenuItem;
import canteen.desktop.service.Money;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Phòng quản lý sửa thực đơn. Món không xóa được vì hóa đơn cũ còn trỏ tới; hết bán thì bỏ dấu "Đang bán". */
public final class MenuView implements Views.Screen {

    private final AppModel model;

    @FXML private TableView<MenuItem> table;
    @FXML private Label formTitle;
    @FXML private TextField name;
    @FXML private TextField price;
    @FXML private ComboBox<String> category;
    @FXML private CheckBox available;

    public MenuView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        Tables.text(table, "Món", 190, MenuItem::name);
        Tables.text(table, "Nhóm", 120, MenuItem::category);
        Tables.number(table, "Giá", 100, m -> Money.text(m.price()));
        Tables.text(table, "Trạng thái", 110, m -> m.available() ? "Đang bán" : "Tạm hết");
        table.getSelectionModel().selectedItemProperty().addListener((o, was, now) -> edit(now));
        edit(null);
    }

    private void edit(MenuItem item) {
        formTitle.setText(item == null ? "Thêm món mới" : "Sửa món");
        name.setText(item == null ? "" : item.name());
        price.setText(item == null ? "" : Money.text(item.price()));
        category.setValue(item == null ? null : item.category());
        category.getEditor().setText(item == null ? "" : item.category());
        available.setSelected(item == null || item.available());
    }

    private void load() {
        model.background(() -> model.backend().menu(), items -> {
            table.getItems().setAll(items);
            category.getItems().setAll(items.stream().map(MenuItem::category).distinct().toList());
            edit(null);
        });
    }

    @FXML
    private void addNew() {
        table.getSelectionModel().clearSelection();
        edit(null);
        name.requestFocus();
    }

    @FXML
    private void save() {
        MenuItem old = table.getSelectionModel().getSelectedItem();
        MenuItem item;
        try {
            int money = Money.parse(price.getText());
            String dish = name.getText().strip();
            String group = category.getEditor().getText().strip();
            if (dish.isEmpty() || group.isEmpty() || money == 0) {
                throw new IllegalArgumentException("Món phải có đủ tên, nhóm và giá lớn hơn 0");
            }
            if (dish.length() > 40 || group.length() > 20) {
                throw new IllegalArgumentException("Tên món tối đa 40 ký tự, nhóm tối đa 20 ký tự");
            }
            item = new MenuItem(old == null ? 0 : old.id(), dish, money, group, available.isSelected());
        } catch (IllegalArgumentException e) {
            model.warn(e.getMessage());
            return;
        }
        model.background(() -> {
            model.backend().saveMenuItem(item);
            return null;
        }, done -> {
            model.say("Đã lưu " + item.name() + ". Hóa đơn cũ vẫn giữ giá lúc bán.");
            load();
        });
    }

    @Override
    public void shown() {
        load();
    }

    @Override
    public void hidden() { }
}
