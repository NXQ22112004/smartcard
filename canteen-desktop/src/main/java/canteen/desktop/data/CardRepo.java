package canteen.desktop.data;

import canteen.desktop.data.CardRow.Status;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/** Bảng cards. Phát hành đi qua ba bước: {@link #start}, {@link #saveKey}, {@link #activate}. */
public final class CardRepo {

    private static final String SELECT = "SELECT c.card_id, c.student_id, s.full_name, c.status, c.public_key,"
            + " c.issued_at, c.expires_at, c.last_counter, c.last_balance"
            + " FROM cards c JOIN students s ON s.student_id = c.student_id";

    private final Database db;

    public CardRepo(Database db) {
        this.db = db;
    }

    /** Ghi sổ trước khi đụng vào thẻ: thẻ ghi được nửa chừng vẫn tra ra được PUK. */
    public void start(long cardId, String studentId, byte[] sealedPuk, LocalDate expiry) {
        db.update("INSERT INTO cards (card_id, student_id, status, puk_enc, expires_at, last_counter)"
                + " VALUES (?, ?, ?, ?, ?, 0)", cardId, studentId, Status.PENDING.name(), sealedPuk, expiry);
    }

    public void saveKey(long cardId, PublicKey key) {
        db.update("UPDATE cards SET public_key = ? WHERE card_id = ?", key.getEncoded(), cardId);
    }

    /** Thẻ đã ghi xong. Mỗi người chỉ có một thẻ dùng được nên thẻ cũ thành "Đã thay". */
    public void activate(long cardId, LocalDateTime now) {
        String owner = find(cardId).orElseThrow(() -> new DataException("CSDL không có thẻ " + cardId)).studentId();
        db.transaction(() -> {
            db.update("DELETE FROM cards WHERE student_id = ? AND status = ? AND public_key IS NULL",
                    owner, Status.PENDING.name());
            db.update("UPDATE cards SET status = ? WHERE student_id = ? AND card_id <> ? AND status IN (?, ?, ?)",
                    Status.REPLACED.name(), owner, cardId, Status.ACTIVE.name(), Status.PENDING.name(),
                    Status.LOST.name());
            db.update("UPDATE cards SET status = ?, issued_at = ? WHERE card_id = ?",
                    Status.ACTIVE.name(), now.truncatedTo(ChronoUnit.SECONDS), cardId);
        });
    }

    /** Phát hành hỏng trước khi thẻ có khóa: chắc chắn chưa có thẻ nào hoạt động, bỏ dòng này đi. */
    public void discardUnfinished(long cardId) {
        db.update("DELETE FROM cards WHERE card_id = ? AND public_key IS NULL", cardId);
    }

    public Optional<CardRow> find(long cardId) {
        return db.query(SELECT + " WHERE c.card_id = ?", CardRepo::read, cardId).stream().findFirst();
    }

    /** Mới nhất đứng trước. {@code text} rỗng thì lấy hết. */
    public List<CardRow> search(String text) {
        String like = "%" + text.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return db.query(SELECT + " WHERE LOWER(c.student_id) LIKE LOWER(?) ESCAPE '!'"
                + " OR LOWER(s.full_name) LIKE LOWER(?) ESCAPE '!' OR CAST(c.card_id AS CHAR(20)) LIKE ? ESCAPE '!'"
                + " ORDER BY c.card_id DESC", CardRepo::read, like, like, like);
    }

    /** Báo mất hoặc bỏ báo mất. Chỉ đổi giữa hai trạng thái này. */
    public boolean setLost(long cardId, boolean lost) {
        return db.update("UPDATE cards SET status = ? WHERE card_id = ? AND status = ?",
                (lost ? Status.LOST : Status.ACTIVE).name(), cardId, (lost ? Status.ACTIVE : Status.LOST).name()) == 1;
    }

    public void saveExpiry(long cardId, LocalDate expiry) {
        db.update("UPDATE cards SET expires_at = ? WHERE card_id = ?", expiry, cardId);
    }

    /** Thẻ vừa nhận một lệnh có chữ ký trường mà không đụng tới tiền. */
    public void saveCounter(long cardId, int counter) {
        db.update("UPDATE cards SET last_counter = ? WHERE card_id = ?", counter, cardId);
    }

    public void saveWallet(long cardId, int balance, int counter) {
        db.update("UPDATE cards SET last_balance = ?, last_counter = ? WHERE card_id = ?", balance, counter, cardId);
    }

    public void terminate(long cardId) {
        db.update("UPDATE cards SET status = ? WHERE card_id = ?", Status.TERMINATED.name(), cardId);
    }

    /** Tiền còn ở những thẻ người này không dùng được nữa, chờ chuyển sang thẻ {@code currentCard}. */
    public int oldBalance(long currentCard) {
        return db.query("SELECT COALESCE(SUM(o.last_balance), 0) FROM cards o JOIN cards c ON c.student_id = o.student_id"
                + " WHERE c.card_id = ? AND o.card_id <> c.card_id AND o.status IN (?, ?)", r -> r.getInt(1),
                currentCard, Status.REPLACED.name(), Status.TERMINATED.name()).get(0);
    }

    /** Tiền đã sang thẻ mới: xóa ở thẻ cũ để không chuyển được lần hai. */
    public void clearOldBalance(long currentCard) {
        String owner = find(currentCard).orElseThrow().studentId();
        db.update("UPDATE cards SET last_balance = 0 WHERE student_id = ? AND card_id <> ? AND status IN (?, ?)",
                owner, currentCard, Status.REPLACED.name(), Status.TERMINATED.name());
    }

    public byte[] sealedPuk(long cardId) {
        return db.query("SELECT puk_enc FROM cards WHERE card_id = ?", r -> r.getBytes(1), cardId).stream().findFirst()
                .orElseThrow(() -> new DataException("CSDL không có thẻ " + cardId));
    }

    private static CardRow read(ResultSet r) throws SQLException {
        return new CardRow(r.getLong("card_id"), r.getString("student_id"), r.getString("full_name"),
                Status.valueOf(r.getString("status")), key(r.getBytes("public_key")),
                r.getObject("issued_at", LocalDateTime.class), r.getObject("expires_at", LocalDate.class),
                r.getInt("last_counter"), r.getInt("last_balance"));
    }

    private static PublicKey key(byte[] encoded) {
        if (encoded == null) {
            return null;
        }
        try {
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
        } catch (GeneralSecurityException e) {
            throw new DataException("Khóa công khai của thẻ trong CSDL bị hỏng", e);
        }
    }
}
