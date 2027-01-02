package canteen.api;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HexFormat;

/** Đổi dữ liệu Java sang byte theo quy ước của thẻ và ngược lại. */
public final class Codec {

    /** Thẻ dùng kiểu short có dấu nên số lớn nhất là 32767. */
    public static final int SHORT_MAX = 32767;
    public static final LocalDate DAY_ZERO = LocalDate.of(2000, 1, 1);

    private static final HexFormat HEX = HexFormat.ofDelimiter(" ").withUpperCase();

    private Codec() { }

    public static String hex(byte[] data) {
        return HEX.formatHex(data);
    }

    /** Đọc chuỗi hex, chấp nhận có hoặc không có khoảng trắng. */
    public static byte[] unhex(String text) {
        return HexFormat.of().parseHex(text.replaceAll("\\s+", ""));
    }

    /** Số không dấu 2 byte, byte cao trước. */
    public static byte[] u2(int value) {
        if (value < 0 || value > SHORT_MAX) {
            throw new IllegalArgumentException("Số phải nằm trong 0.." + SHORT_MAX + ": " + value);
        }
        return new byte[] {(byte) (value >> 8), (byte) value};
    }

    /** Mã thẻ dạng 8 byte như ghi trên thẻ. */
    public static byte[] cardId(long number) {
        return ByteBuffer.allocate(Commands.CARD_ID_LEN).putLong(number).array();
    }

    public static int u2(byte[] data, int offset) {
        return (data[offset] & 0xFF) << 8 | data[offset + 1] & 0xFF;
    }

    /** Số tiền của một giao dịch, đơn vị nghìn đồng, phải lớn hơn 0. */
    static byte[] amount(int amountK) {
        if (amountK <= 0) {
            throw new IllegalArgumentException("Số tiền phải lớn hơn 0");
        }
        return u2(amountK);
    }

    /** Đổi đồng sang nghìn đồng. 25.000 đ thành 25. */
    public static int toThousands(long dong) {
        if (dong % 1000 != 0) {
            throw new IllegalArgumentException("Số tiền phải là bội số của 1.000 đ: " + dong);
        }
        return Math.toIntExact(dong / 1000);
    }

    /** Số ngày tính từ 01/01/2000. 02/12/2026 thành 9832. */
    public static int toDays(LocalDate date) {
        return Math.toIntExact(ChronoUnit.DAYS.between(DAY_ZERO, date));
    }

    public static LocalDate fromDays(int days) {
        return DAY_ZERO.plusDays(days);
    }

    /**
     * Chữ UTF-8 trong ô có độ dài cố định, thiếu thì đệm 00. Chữ có dấu được gộp về một ký tự (NFC):
     * chép từ vài phần mềm, "ế" là ba ký tự rời và tốn gấp đôi chỗ trên thẻ.
     */
    static byte[] fixedText(String text, int length, String what) {
        byte[] utf8 = Normalizer.normalize(text, Normalizer.Form.NFC).getBytes(StandardCharsets.UTF_8);
        if (utf8.length > length) {
            throw new IllegalArgumentException(what + " quá dài: " + utf8.length + " byte, tối đa "
                    + length + " (chữ có dấu tốn 2–3 byte)");
        }
        return Arrays.copyOf(utf8, length);
    }

    static String text(byte[] data, int offset, int length) {
        int end = offset;
        while (end < offset + length && data[end] != 0) {
            end++;
        }
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    /** PIN/PUK: đúng số chữ số, mỗi chữ số một byte ASCII. */
    static byte[] digits(char[] value, int length, String what) {
        if (value.length != length) {
            throw new IllegalArgumentException(what + " phải có đúng " + length + " chữ số");
        }
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            if (value[i] < '0' || value[i] > '9') {
                throw new IllegalArgumentException(what + " chỉ được gồm chữ số 0-9");
            }
            out[i] = (byte) value[i];
        }
        return out;
    }

    /** Số nguyên lớn thành đúng {@code length} byte, bỏ byte dấu mà BigInteger thêm vào. */
    static byte[] unsigned(BigInteger value, int length) {
        byte[] raw = value.toByteArray();
        int from = raw.length > length && raw[0] == 0 ? 1 : 0;
        int size = raw.length - from;
        if (size > length) {
            throw new IllegalArgumentException("Khóa dài hơn " + length * 8 + " bit");
        }
        byte[] out = new byte[length];
        System.arraycopy(raw, from, out, length - size, size);
        return out;
    }

    public static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
