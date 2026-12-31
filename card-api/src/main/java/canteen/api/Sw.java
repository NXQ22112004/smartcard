package canteen.api;

/** Mã trạng thái (status word) của thẻ. Danh sách đầy đủ: docs/APDU.md. */
public final class Sw {

    public static final int OK = 0x9000;

    // Chuẩn ISO 7816-4
    public static final int WRONG_LENGTH = 0x6700;
    public static final int SECURITY_NOT_SATISFIED = 0x6982;
    public static final int BLOCKED = 0x6983;
    public static final int WRONG_STATE = 0x6985;
    public static final int WRONG_DATA = 0x6A80;
    public static final int APPLET_NOT_FOUND = 0x6A82;
    public static final int WRONG_P1P2 = 0x6A86;
    public static final int INS_NOT_SUPPORTED = 0x6D00;
    public static final int CLA_NOT_SUPPORTED = 0x6E00;

    // Riêng của thẻ căn tin: ISO dành dải 9XXX (trừ 9000) cho ứng dụng tự định nghĩa
    public static final int INSUFFICIENT_FUNDS = 0x9401;
    public static final int WALLET_FULL = 0x9402;
    public static final int DAILY_LIMIT = 0x9403;
    public static final int BAD_SCHOOL_SIGNATURE = 0x9404;
    public static final int WRONG_COUNTER = 0x9405;

    private Sw() { }

    /** 63Cx: sai PIN/PUK, còn x lần. */
    public static boolean isWrongPin(int sw) {
        return (sw & 0xFFF0) == 0x63C0;
    }

    public static String describe(int sw) {
        if (isWrongPin(sw)) {
            int left = sw & 0x0F;
            return left == 0 ? "Sai mã, đã hết lượt thử" : "Sai mã, còn " + left + " lần thử";
        }
        return switch (sw) {
            case OK -> "Thành công";
            case WRONG_LENGTH -> "Sai độ dài dữ liệu";
            case SECURITY_NOT_SATISFIED -> "Chưa nhập PIN";
            case BLOCKED -> "Mã đã bị khóa, liên hệ phòng quản lý";
            case WRONG_STATE -> "Thẻ không ở trạng thái phù hợp với lệnh này";
            case WRONG_DATA -> "Dữ liệu gửi xuống không hợp lệ";
            case APPLET_NOT_FOUND -> "Thẻ không có applet căn tin";
            case WRONG_P1P2 -> "Sai tham số P1/P2";
            case INS_NOT_SUPPORTED -> "Thẻ chưa hỗ trợ lệnh này";
            case CLA_NOT_SUPPORTED -> "Sai nhóm lệnh (CLA)";
            case INSUFFICIENT_FUNDS -> "Số dư không đủ";
            case WALLET_FULL -> "Vượt số dư tối đa của ví";
            case DAILY_LIMIT -> "Vượt hạn mức chi tiêu hôm nay";
            case BAD_SCHOOL_SIGNATURE -> "Thiếu chữ ký của trường, hoặc chữ ký không hợp lệ";
            case WRONG_COUNTER -> "Lệnh cũ hoặc sai thứ tự (counter không khớp)";
            default -> String.format("Lỗi không xác định từ thẻ (%04X)", sw);
        };
    }
}
