package canteen.desktop.data;

import canteen.api.WalletEntry;
import canteen.desktop.data.TxRow.Status;
import canteen.desktop.data.TxRow.Type;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/** Bảng transactions, sổ cái của mọi thẻ. */
public final class TransactionRepo {

    private static final String SELECT = "SELECT id, card_id, type, amount, status, expected_counter, card_counter,"
            + " balance_after, tx_day, signature, created_at FROM transactions";

    private final Database db;

    public TransactionRepo(Database db) {
        this.db = db;
    }

    /** Ghi ý định trước khi gửi lệnh xuống thẻ. */
    public long start(long cardId, Type type, int amount, int expectedCounter, LocalDate day, Integer staffId) {
        return db.insert("INSERT INTO transactions (card_id, type, amount, status, expected_counter, tx_day, staff_id,"
                        + " created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                cardId, type.name(), amount, Status.PENDING.name(), expectedCounter, day, staffId, now());
    }

    /** Có biên nhận. Cặp (thẻ, counter) là duy nhất nên một giao dịch của thẻ không vào sổ hai lần được. */
    public void confirm(long id, int balance, int counter, byte[] nonce, byte[] signature) {
        db.update("UPDATE transactions SET status = ?, balance_after = ?, card_counter = ?, nonce = ?, signature = ?"
                + " WHERE id = ?", Status.CONFIRMED.name(), balance, counter, nonce, signature, id);
    }

    public void fail(long id) {
        db.update("UPDATE transactions SET status = ? WHERE id = ?", Status.FAILED.name(), id);
    }

    /** Giao dịch có trên thẻ mà sổ không hề biết: chép lại từ lịch sử của thẻ. */
    public void recover(long cardId, WalletEntry entry) {
        db.update("INSERT INTO transactions (card_id, type, amount, status, expected_counter, card_counter,"
                        + " balance_after, tx_day, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                cardId, (entry.topUp() ? Type.TOPUP : Type.PAY).name(), entry.amount(), Status.CONFIRMED.name(),
                entry.counter(), entry.counter(), entry.balance(), entry.day(), now());
    }

    public Optional<TxRow> find(long id) {
        return db.query(SELECT + " WHERE id = ?", TransactionRepo::read, id).stream().findFirst();
    }

    public List<TxRow> pending(long cardId) {
        return db.query(SELECT + " WHERE card_id = ? AND status = ? ORDER BY id", TransactionRepo::read,
                cardId, Status.PENDING.name());
    }

    /** Giao dịch còn treo ở các thẻ cũ của chủ thẻ này: thẻ cũ đã mất thì không bao giờ biết được kết quả. */
    public List<TxRow> pendingOnOldCards(long currentCard) {
        return db.query(SELECT + " WHERE status = ? AND card_id <> ? AND card_id IN (SELECT o.card_id FROM cards o"
                        + " JOIN cards c ON c.student_id = o.student_id WHERE c.card_id = ?) ORDER BY id",
                TransactionRepo::read, Status.PENDING.name(), currentCard, currentCard);
    }

    public boolean knows(long cardId, int counter) {
        return !db.query("SELECT id FROM transactions WHERE card_id = ? AND card_counter = ?", r -> r.getLong(1),
                cardId, counter).isEmpty();
    }

    /** Giao dịch mới nhất đã xác nhận của thẻ. */
    public Optional<TxRow> latest(long cardId) {
        return db.query(SELECT + " WHERE card_id = ? AND card_counter IS NOT NULL ORDER BY card_counter DESC LIMIT 1",
                TransactionRepo::read, cardId).stream().findFirst();
    }

    /** Mọi giao dịch đã xác nhận trong khoảng ngày, để xuất báo cáo. */
    public List<TxRow> between(LocalDate from, LocalDate to) {
        return db.query(SELECT + " WHERE status = ? AND tx_day BETWEEN ? AND ? ORDER BY id", TransactionRepo::read,
                Status.CONFIRMED.name(), from, to);
    }

    /** Giao dịch đã xác nhận của một người, tính cả các thẻ cũ, mới nhất đứng trước. */
    public List<TxRow> ofOwner(long cardId, int count) {
        return db.query(SELECT + " WHERE status = ? AND card_id IN (SELECT o.card_id FROM cards o"
                        + " JOIN cards c ON c.student_id = o.student_id WHERE c.card_id = ?) ORDER BY id DESC LIMIT ?",
                TransactionRepo::read, Status.CONFIRMED.name(), cardId, count);
    }

    private static TxRow read(ResultSet r) throws SQLException {
        return new TxRow(r.getLong("id"), r.getLong("card_id"), Type.valueOf(r.getString("type")), r.getInt("amount"),
                Status.valueOf(r.getString("status")), r.getInt("expected_counter"),
                r.getObject("card_counter", Integer.class), r.getObject("balance_after", Integer.class),
                r.getObject("tx_day", LocalDate.class), r.getBytes("signature") != null,
                r.getObject("created_at", LocalDateTime.class));
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
