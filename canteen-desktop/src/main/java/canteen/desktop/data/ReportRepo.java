package canteen.desktop.data;

import java.time.LocalDate;
import java.util.List;

/** Các câu thống kê. Chỉ tính giao dịch thẻ đã xác nhận. */
public final class ReportRepo {

    /** @param topUps tiền mới thu, không tính số dư chuyển từ thẻ cũ sang thẻ mới */
    public record Summary(int revenue, int payments, int topUps, int alerts) { }

    public record DayTotal(LocalDate day, int amount) { }

    public record ItemTotal(String name, int qty, int amount) { }

    public record CashierTotal(LocalDate day, String cashier, int orders, int amount) { }

    private static final String PAID = " t.type = 'PAY' AND t.status = 'CONFIRMED' AND t.tx_day BETWEEN ? AND ?";

    private final Database db;

    public ReportRepo(Database db) {
        this.db = db;
    }

    public Summary summary(LocalDate from, LocalDate to) {
        return db.query("SELECT COALESCE(SUM(CASE WHEN type = 'PAY' THEN amount ELSE 0 END), 0),"
                        + " COALESCE(SUM(CASE WHEN type = 'PAY' THEN 1 ELSE 0 END), 0),"
                        + " COALESCE(SUM(CASE WHEN type = 'TOPUP' THEN amount ELSE 0 END), 0),"
                        + " (SELECT COUNT(*) FROM audit_log WHERE action IN ('FORGED_CARD', 'MISMATCH')"
                        + " AND created_at >= ? AND created_at < ?)"
                        + " FROM transactions WHERE status = 'CONFIRMED' AND tx_day BETWEEN ? AND ?",
                r -> new Summary(r.getInt(1), r.getInt(2), r.getInt(3), r.getInt(4)),
                from.atStartOfDay(), to.plusDays(1).atStartOfDay(), from, to).get(0);
    }

    public List<DayTotal> revenueByDay(LocalDate from, LocalDate to) {
        return db.query("SELECT t.tx_day, SUM(t.amount) FROM transactions t WHERE" + PAID
                        + " GROUP BY t.tx_day ORDER BY t.tx_day",
                r -> new DayTotal(r.getObject(1, LocalDate.class), r.getInt(2)), from, to);
    }

    public List<ItemTotal> items(LocalDate from, LocalDate to) {
        return db.query("SELECT m.name, SUM(i.qty) AS sold, SUM(i.qty * i.unit_price) FROM order_items i"
                        + " JOIN menu_items m ON m.id = i.item_id JOIN orders o ON o.id = i.order_id"
                        + " JOIN transactions t ON t.id = o.transaction_id WHERE" + PAID
                        + " GROUP BY m.id, m.name ORDER BY sold DESC, m.name",
                r -> new ItemTotal(r.getString(1), r.getInt(2), r.getInt(3)), from, to);
    }

    /** Mỗi ngày của một thu ngân tính là một ca. */
    public List<CashierTotal> cashiers(LocalDate from, LocalDate to) {
        return db.query("SELECT t.tx_day, s.username, COUNT(*), SUM(o.total) FROM orders o"
                        + " JOIN staff s ON s.id = o.cashier_id JOIN transactions t ON t.id = o.transaction_id WHERE" + PAID
                        + " GROUP BY t.tx_day, s.username ORDER BY t.tx_day DESC, s.username",
                r -> new CashierTotal(r.getObject(1, LocalDate.class), r.getString(2), r.getInt(3), r.getInt(4)), from, to);
    }

    /** Chi tiêu từng ngày của một người, tính cả các thẻ cũ. */
    public List<DayTotal> spending(long cardId, LocalDate from, LocalDate to) {
        return db.query("SELECT t.tx_day, SUM(t.amount) FROM transactions t JOIN cards c ON c.card_id = t.card_id"
                        + " JOIN cards mine ON mine.student_id = c.student_id WHERE mine.card_id = ? AND" + PAID
                        + " GROUP BY t.tx_day ORDER BY t.tx_day",
                r -> new DayTotal(r.getObject(1, LocalDate.class), r.getInt(2)), cardId, from, to);
    }
}
