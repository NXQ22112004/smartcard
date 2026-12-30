package canteen.api;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Một lệnh APDU gửi xuống thẻ: CLA INS P1 P2 [Lc Data] [Le].
 * Tạo lệnh qua {@link Commands}, không tự ghép byte ở nơi khác.
 */
public final class Command {

    /** Không yêu cầu thẻ trả dữ liệu. */
    public static final int NO_LE = -1;
    /** Le = 00: thẻ trả bao nhiêu nhận bấy nhiêu (tối đa 256 byte). */
    public static final int LE_MAX = 0;

    private static final int NOTHING_SECRET = Integer.MAX_VALUE;

    private final String name;
    private final int cla;
    private final int ins;
    private final int p1;
    private final int p2;
    private final byte[] data;
    private final int le;
    private final int secretFrom;

    private Command(String name, int cla, int ins, int p1, int p2, byte[] data, int le, int secretFrom) {
        if (data.length > 255) {
            throw new IllegalArgumentException(name + ": dữ liệu dài " + data.length + " byte, tối đa 255");
        }
        this.name = name;
        this.cla = cla;
        this.ins = ins;
        this.p1 = p1;
        this.p2 = p2;
        this.data = data;
        this.le = le;
        this.secretFrom = secretFrom;
    }

    static Command of(String name, int cla, int ins, int p1, int p2, byte[] data, int le) {
        return new Command(name, cla, ins, p1, p2, data, le, NOTHING_SECRET);
    }

    /** Đánh dấu dữ liệu từ vị trí {@code offset} là PIN/PUK: che trong nhật ký, xóa sau khi gửi. */
    Command secretFrom(int offset) {
        return new Command(name, cla, ins, p1, p2, data, le, offset);
    }

    public String name() {
        return name;
    }

    /** Dãy byte gửi xuống thẻ. */
    public byte[] toBytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream(6 + data.length);
        out.write(cla);
        out.write(ins);
        out.write(p1);
        out.write(p2);
        if (data.length > 0) {
            out.write(data.length);
            out.write(data, 0, data.length);
        }
        if (le != NO_LE) {
            out.write(le);
        }
        return out.toByteArray();
    }

    /** Dạng hex để ghi nhật ký; byte PIN/PUK hiện thành **. */
    public String toLogString() {
        StringBuilder s = new StringBuilder(Codec.hex(new byte[] {(byte) cla, (byte) ins, (byte) p1, (byte) p2}));
        if (data.length > 0) {
            s.append(String.format(" %02X", data.length));
            for (int i = 0; i < data.length; i++) {
                s.append(i >= secretFrom ? " **" : String.format(" %02X", data[i] & 0xFF));
            }
        }
        if (le != NO_LE) {
            s.append(String.format(" %02X", le));
        }
        return s.toString();
    }

    /** Xóa PIN/PUK khỏi bộ nhớ. Lệnh có PIN chỉ gửi được một lần. */
    public void wipeSecret() {
        if (secretFrom < data.length) {
            Arrays.fill(data, secretFrom, data.length, (byte) 0);
        }
    }

    @Override
    public String toString() {
        return name + " " + toLogString();
    }
}
