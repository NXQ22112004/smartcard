package canteen.api;

/** Thao tác với thẻ không thành công. Màn hình dựa vào {@link #kind()} để chọn cách báo. */
public class CardOpException extends Exception {

    public enum Kind {
        /** Sai PIN/PUK, xem {@link CardOpException#triesLeft()}. */
        WRONG_PIN,
        BLOCKED,
        PIN_REQUIRED,
        WRONG_STATE,
        INSUFFICIENT_FUNDS,
        LIMIT_EXCEEDED,
        BAD_SIGNATURE,
        /** Không có thẻ, thẻ bị rút hoặc mất kết nối đầu đọc. */
        DISCONNECTED,
        /** Phần mềm từ chối làm việc với thẻ: thẻ giả, thẻ lạ, đã báo mất... */
        NOT_TRUSTED,
        /** Thẻ không phải thẻ căn tin, hoặc khác phiên bản bảng lệnh. */
        INCOMPATIBLE,
        /** Lỗi lập trình hoặc lỗi chưa phân loại. */
        OTHER
    }

    private static final int NO_SW = -1;

    private final Kind kind;
    private final int sw;

    public CardOpException(Kind kind, String message) {
        this(kind, message, null);
    }

    public CardOpException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.sw = NO_SW;
    }

    /** Lỗi do thẻ trả về mã khác 9000. */
    public CardOpException(String command, int sw) {
        super(Sw.describe(sw) + " (" + command + ", " + String.format("%04X", sw) + ")");
        this.kind = kindOf(sw);
        this.sw = sw;
    }

    public Kind kind() {
        return kind;
    }

    /** Mã thẻ trả về, hoặc -1 nếu lỗi không đến từ thẻ. */
    public int sw() {
        return sw;
    }

    public int triesLeft() {
        return kind == Kind.WRONG_PIN ? sw & 0x0F : -1;
    }

    private static Kind kindOf(int sw) {
        if (Sw.isWrongPin(sw)) {
            return Kind.WRONG_PIN;
        }
        return switch (sw) {
            case Sw.BLOCKED -> Kind.BLOCKED;
            case Sw.SECURITY_NOT_SATISFIED -> Kind.PIN_REQUIRED;
            case Sw.WRONG_STATE -> Kind.WRONG_STATE;
            case Sw.INSUFFICIENT_FUNDS -> Kind.INSUFFICIENT_FUNDS;
            case Sw.DAILY_LIMIT, Sw.WALLET_FULL -> Kind.LIMIT_EXCEEDED;
            case Sw.BAD_SCHOOL_SIGNATURE, Sw.WRONG_COUNTER -> Kind.BAD_SIGNATURE;
            case Sw.APPLET_NOT_FOUND -> Kind.INCOMPATIBLE;
            default -> Kind.OTHER;
        };
    }
}
