package canteen.desktop.data;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Một kết nối JDBC dùng chung. Mọi câu lệnh đều dùng tham số {@code ?}, không ghép chuỗi SQL.
 * MySQL tự ngắt kết nối để không quá lâu nên trước mỗi việc đều thử lại kết nối.
 */
public final class Database implements AutoCloseable {

    @FunctionalInterface
    public interface Row<T> {
        T read(ResultSet row) throws SQLException;
    }

    private static final int CHECK_SECONDS = 2;

    private final AppConfig config;
    private Connection connection;
    private boolean inTransaction;

    public Database(AppConfig config) {
        this(config, true);
    }

    /** {@code prepare} false: dùng CSDL đúng như nó đang có, không tạo thêm bảng. */
    public Database(AppConfig config, boolean prepare) {
        this.config = config;
        if (!prepare) {
            return;
        }
        for (String statement : schema()) {
            update(statement);
        }
        addColumnIfMissing("cards", "last_balance", "INT NOT NULL DEFAULT 0");   // CSDL tạo từ bản chưa có ví tiền
    }

    private void addColumnIfMissing(String table, String column, String definition) {
        try {
            query("SELECT " + column + " FROM " + table + " WHERE 1 = 0", row -> null);
        } catch (DataException missing) {
            update("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    public String name() {
        return config.embedded() ? "H2 trong máy" : "MySQL";
    }

    public synchronized <T> List<T> query(String sql, Row<T> row, Object... values) {
        try (PreparedStatement statement = prepare(sql, values); ResultSet rows = statement.executeQuery()) {
            List<T> all = new ArrayList<>();
            while (rows.next()) {
                all.add(row.read(rows));
            }
            return all;
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    /** @return số dòng bị thay đổi */
    public synchronized int update(String sql, Object... values) {
        try (PreparedStatement statement = prepare(sql, values)) {
            return statement.executeUpdate();
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    /** Thêm một dòng, trả về khóa chính mà CSDL tự tăng. */
    public synchronized long insert(String sql, Object... values) {
        try (PreparedStatement statement = bind(
                connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS), values)) {
            statement.executeUpdate();
            try (ResultSet key = statement.getGeneratedKeys()) {
                key.next();
                return key.getLong(1);
            }
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    /** Mọi thay đổi trong {@code work} cùng thành công, hoặc cùng không có gì xảy ra. Gọi lồng nhau thì gộp làm một. */
    public synchronized void transaction(Runnable work) {
        if (inTransaction) {
            work.run();
            return;
        }
        try {
            Connection c = connection();
            c.setAutoCommit(false);
            inTransaction = true;
            try {
                work.run();
                c.commit();
            } catch (RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                inTransaction = false;
                c.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw failure(e);
        }
    }

    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        return bind(connection().prepareStatement(sql), values);
    }

    private static PreparedStatement bind(PreparedStatement statement, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            statement.setObject(i + 1, values[i]);
        }
        return statement;
    }

    private Connection connection() throws SQLException {
        if (connection == null || !inTransaction && !connection.isValid(CHECK_SECONDS)) {
            close();
            connection = config.embedded()
                    ? DriverManager.getConnection("jdbc:h2:file:" + config.folder().toAbsolutePath().resolve("can-tin")
                            + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE")
                    : DriverManager.getConnection(config.dbUrl(), config.dbUser(), config.dbPassword());
        }
        return connection;
    }

    private DataException failure(SQLException e) {
        if (e instanceof SQLIntegrityConstraintViolationException) {
            return new DataException("CSDL từ chối vì dữ liệu bị trùng hoặc thiếu liên kết: " + e.getMessage(), e);
        }
        if (config.embedded() && e.getErrorCode() == org.h2.api.ErrorCode.DATABASE_ALREADY_OPEN_1) {
            return new DataException("Phần mềm đang mở ở một cửa sổ khác. Đóng cửa sổ đó rồi mở lại.", e);
        }
        return new DataException("Lỗi CSDL (" + name() + "): " + e.getMessage(), e);
    }

    private static List<String> schema() {
        try (InputStream in = Database.class.getResourceAsStream("schema.sql")) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
            return Arrays.stream(text.split(";")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        } catch (IOException e) {
            throw new DataException("Thiếu file schema.sql trong phần mềm", e);
        }
    }

    @Override
    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                // Đằng nào cũng đang bỏ kết nối này
            }
            connection = null;
        }
    }
}
