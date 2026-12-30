package canteen.desktop.ui;

/** Rút gọn dòng nhật ký APDU dài để dễ chiếu khi demo. */
final class LogText {

    private static final int HEAD_BYTES = 24;
    private static final int TAIL_BYTES = 3;

    private LogText() { }

    /** Dòng gồm: hướng, dãy hex, ba khoảng trắng, tên lệnh. Chỉ phần giữa của dãy hex bị thay bằng số byte ẩn. */
    static String shorten(String line) {
        int end = line.indexOf("   ");
        if (end < 0 || !(line.startsWith(">> ") || line.startsWith("<< "))) {
            return line;
        }
        String hex = line.substring(3, end);
        int bytes = (hex.length() + 1) / 3;
        int hidden = bytes - HEAD_BYTES - TAIL_BYTES;
        if (hidden <= TAIL_BYTES) {
            return line;
        }
        return line.substring(0, 3) + hex.substring(0, HEAD_BYTES * 3) + "… " + hidden + " byte … "
                + hex.substring(hex.length() - TAIL_BYTES * 3 + 1) + line.substring(end);
    }
}
