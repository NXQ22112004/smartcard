package canteen.desktop.data;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Bảng orders và order_items: hóa đơn bán hàng. */
public final class OrderRepo {

    /** Một dòng trong giỏ hàng hoặc hóa đơn. */
    public record Line(int itemId, String name, int unitPrice, int qty) {
        public int total() {
            return unitPrice * qty;
        }
    }

    public record Order(long id, long transactionId, String cashier, int total, LocalDateTime createdAt,
                        List<Line> lines) { }

    private final Database db;

    public OrderRepo(Database db) {
        this.db = db;
    }

    public void add(long transactionId, int cashierId, List<Line> lines) {
        db.transaction(() -> {
            long id = db.insert("INSERT INTO orders (transaction_id, cashier_id, total, created_at) VALUES (?, ?, ?, ?)",
                    transactionId, cashierId, lines.stream().mapToInt(Line::total).sum(),
                    LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
            for (Line line : lines) {
                db.update("INSERT INTO order_items (order_id, item_id, qty, unit_price) VALUES (?, ?, ?, ?)",
                        id, line.itemId(), line.qty(), line.unitPrice());
            }
        });
    }

    public Order ofTransaction(long transactionId) {
        List<Line> lines = db.query("SELECT i.item_id, m.name, i.unit_price, i.qty FROM order_items i"
                        + " JOIN menu_items m ON m.id = i.item_id JOIN orders o ON o.id = i.order_id"
                        + " WHERE o.transaction_id = ? ORDER BY i.item_id",
                r -> new Line(r.getInt(1), r.getString(2), r.getInt(3), r.getInt(4)), transactionId);
        return db.query("SELECT o.id, s.username, o.total, o.created_at FROM orders o JOIN staff s ON s.id = o.cashier_id"
                        + " WHERE o.transaction_id = ?",
                r -> new Order(r.getLong(1), transactionId, r.getString(2), r.getInt(3),
                        r.getObject(4, LocalDateTime.class), lines), transactionId)
                .stream().findFirst()
                .orElseThrow(() -> new DataException("Không có hóa đơn cho giao dịch " + transactionId));
    }
}
