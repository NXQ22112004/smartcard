package canteen.desktop.data;

import java.util.List;

/** Bảng menu_items: thực đơn. */
public final class MenuRepo {

    /** {@code id} bằng 0 là món chưa lưu. Giá tính bằng nghìn đồng. */
    public record MenuItem(int id, String name, int price, String category, boolean available) { }

    private final Database db;

    public MenuRepo(Database db) {
        this.db = db;
    }

    public List<MenuItem> all() {
        return db.query("SELECT id, name, price, category, available FROM menu_items ORDER BY category, name",
                r -> new MenuItem(r.getInt(1), r.getString(2), r.getInt(3), r.getString(4), r.getBoolean(5)));
    }

    public void save(MenuItem item) {
        if (item.id() == 0) {
            db.update("INSERT INTO menu_items (name, price, category, available) VALUES (?, ?, ?, ?)",
                    item.name(), item.price(), item.category(), item.available());
        } else {
            db.update("UPDATE menu_items SET name = ?, price = ?, category = ?, available = ? WHERE id = ?",
                    item.name(), item.price(), item.category(), item.available(), item.id());
        }
    }

    public void addSamplesIfEmpty() {
        if (all().isEmpty()) {
            for (MenuItem item : List.of(
                    new MenuItem(0, "Cơm gà", 30, "Món chính", true), new MenuItem(0, "Cơm sườn", 35, "Món chính", true),
                    new MenuItem(0, "Bún chả", 35, "Món chính", true), new MenuItem(0, "Phở bò", 40, "Món chính", true),
                    new MenuItem(0, "Bánh mì", 20, "Ăn nhẹ", true), new MenuItem(0, "Sữa chua", 10, "Ăn nhẹ", true),
                    new MenuItem(0, "Trà đá", 5, "Đồ uống", true), new MenuItem(0, "Nước cam", 15, "Đồ uống", true))) {
                save(item);
            }
        }
    }
}
