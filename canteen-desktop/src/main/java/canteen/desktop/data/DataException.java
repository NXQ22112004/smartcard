package canteen.desktop.data;

/** Lỗi cấu hình, CSDL hoặc kho khóa. Câu báo lỗi viết cho người dùng đọc. */
public final class DataException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DataException(String message) {
        super(message);
    }

    public DataException(String message, Throwable cause) {
        super(message, cause);
    }
}
