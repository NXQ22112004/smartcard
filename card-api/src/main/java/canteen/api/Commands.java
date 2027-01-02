package canteen.api;

import java.math.BigInteger;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;

/**
 * Bảng APDU của thẻ căn tin viết bằng code: mỗi hàm tạo đúng một lệnh trong docs/APDU.md.
 * Đổi bảng lệnh thì sửa cả ba nơi: docs/APDU.md, lớp này và CanteenApplet, rồi tăng PROTOCOL_VERSION.
 */
public final class Commands {

    /** Phiên bản 1.3 của bảng lệnh; phải trùng với byte đầu của GET_STATUS. */
    public static final int PROTOCOL_VERSION = 0x13;

    public static final byte[] PACKAGE_AID = Codec.unhex("F0 43 41 4E 54 45 45 4E");
    public static final byte[] APPLET_AID = Codec.unhex("F0 43 41 4E 54 45 45 4E 01");

    public static final int CARD_ID_LEN = 8;
    public static final int PIN_LEN = 6;
    public static final int PUK_LEN = 8;
    public static final int RSA_LEN = 128;
    public static final int NONCE_LEN = 8;
    public static final int CHALLENGE_LEN = 16;
    public static final int PHOTO_BLOCK = 240;
    public static final int PHOTO_MAX = 8192;

    private static final int CLA = 0x80;
    private static final byte[] NONE = new byte[0];

    private Commands() { }

    /** Tham số cài applet theo chuẩn: độ dài AID | AID | hai phần tùy chọn để trống. */
    public static byte[] installParameters() {
        return Codec.concat(new byte[] {(byte) APPLET_AID.length}, APPLET_AID, new byte[2]);
    }

    // ---- Chuẩn ISO 7816-4 ----

    public static Command select() {
        return Command.of("SELECT", 0x00, 0xA4, 0x04, 0x00, APPLET_AID.clone(), Command.NO_LE);
    }

    // ---- Mảng 1: vòng đời thẻ ----

    public static Command getStatus() {
        return read("GET_STATUS", 0x10, 0, 0);
    }

    public static Command issueInit(byte[] cardId, char[] pin, char[] puk) {
        byte[] data = Codec.concat(exact(cardId, CARD_ID_LEN, "cardId"),
                Codec.digits(pin, PIN_LEN, "PIN"), Codec.digits(puk, PUK_LEN, "PUK"));
        return write("ISSUE_INIT", 0x11, 0, 0, data).secretFrom(CARD_ID_LEN);
    }

    public static Command setSchoolKey(RSAPublicKey key) {
        return write("SET_SCHOOL_KEY", 0x12, 0, 0, Codec.concat(
                Codec.unsigned(key.getModulus(), RSA_LEN), minimal(key.getPublicExponent())));
    }

    public static Command getPublicKey() {
        return read("GET_PUBLIC_KEY", 0x13, 0, 0);
    }

    public static Command issueFinish() {
        return write("ISSUE_FINISH", 0x14, 0, 0, NONE);
    }

    public static Command terminate(byte[] schoolSignature) {
        return write("TERMINATE", 0xF0, 0, 0, signature(schoolSignature));
    }

    // ---- Mảng 2: PIN và PUK ----

    public static Command verifyPin(char[] pin) {
        return write("VERIFY_PIN", 0x20, 0, 0, Codec.digits(pin, PIN_LEN, "PIN")).secretFrom(0);
    }

    public static Command changePin(char[] oldPin, char[] newPin) {
        return write("CHANGE_PIN", 0x21, 0, 0, Codec.concat(
                Codec.digits(oldPin, PIN_LEN, "PIN cũ"), Codec.digits(newPin, PIN_LEN, "PIN mới"))).secretFrom(0);
    }

    public static Command unblockPin(char[] puk, char[] newPin) {
        return write("UNBLOCK_PIN", 0x22, 0, 0, Codec.concat(
                Codec.digits(puk, PUK_LEN, "PUK"), Codec.digits(newPin, PIN_LEN, "PIN mới"))).secretFrom(0);
    }

    public static Command logout() {
        return write("LOGOUT", 0x23, 0, 0, NONE);
    }

    // ---- Mảng 3: hồ sơ và ảnh ----

    /** Ghi hồ sơ lúc phát hành (thẻ còn trắng). */
    public static Command writeProfile(ProfileRecord profile) {
        return write("WRITE_DATA hồ sơ", 0x30, 0x01, 0, profile.toBytes());
    }

    /** Sửa hồ sơ khi thẻ đã hoạt động: phải nhập PIN và có chữ ký của trường. */
    public static Command writeProfile(ProfileRecord profile, byte[] schoolSignature) {
        return write("WRITE_DATA hồ sơ", 0x30, 0x01, 0, Codec.concat(profile.toBytes(), signature(schoolSignature)));
    }

    public static Command writePhotoBlock(int block, byte[] data) {
        if (block < 0 || block * PHOTO_BLOCK >= PHOTO_MAX) {
            throw new IllegalArgumentException("Số khối ảnh không hợp lệ: " + block);
        }
        if (data.length == 0 || data.length > PHOTO_BLOCK || data.length % 16 != 0) {
            throw new IllegalArgumentException("Khối ảnh phải dài 16..240 byte và chia hết cho 16");
        }
        return write("WRITE_DATA ảnh", 0x30, 0x02, block, data.clone());
    }

    public static Command commitPhoto(int totalLength) {
        if (totalLength < 0 || totalLength > PHOTO_MAX) {
            throw new IllegalArgumentException("Độ dài ảnh không hợp lệ: " + totalLength);
        }
        return write("WRITE_DATA chốt ảnh", 0x30, 0x03, 0, Codec.u2(totalLength));
    }

    public static Command readProfile() {
        return read("READ_DATA hồ sơ", 0x31, 0x01, 0);
    }

    public static Command readPhotoBlock(int block) {
        return read("READ_DATA ảnh", 0x31, 0x02, block);
    }

    public static Command setPhone(String phone) {
        return write("SET_PHONE", 0x32, 0, 0, Codec.digits(phone.toCharArray(), ProfileRecord.PHONE_LEN, "SĐT"));
    }

    /** Chỉ để demo: đọc đúng những byte đang nằm trong EEPROM (IV 16 + hồ sơ đã mã hóa 112). */
    public static Command readRawProfile() {
        return read("READ_RAW hồ sơ", 0xF1, 0x01, 0);
    }

    /** Chỉ để demo: khối ảnh đã mã hóa. */
    public static Command readRawPhotoBlock(int block) {
        return read("READ_RAW ảnh", 0xF1, 0x02, block);
    }

    /** Chỉ để demo: IV 16, ví đã mã hóa 16, rồi 10 ô lịch sử đã mã hóa. */
    public static Command readRawWallet() {
        return read("READ_RAW ví", 0xF1, 0x03, 0);
    }

    // ---- Mảng 4: xác thực thẻ ----

    public static Command internalAuth(byte[] challenge) {
        return Command.of("INTERNAL_AUTH", CLA, 0x50, 0, 0,
                exact(challenge, CHALLENGE_LEN, "số ngẫu nhiên").clone(), Command.LE_MAX);
    }

    // ---- Mảng 5: ví ----

    public static Command getBalance() {
        return read("GET_BALANCE", 0x40, 0, 0);
    }

    public static Command topUp(int amountK, int day, int counter, byte[] nonce, byte[] schoolSignature) {
        return Command.of("TOPUP", CLA, 0x41, 0, 0, Codec.concat(Codec.amount(amountK), Codec.u2(day),
                Codec.u2(counter), exact(nonce, NONCE_LEN, "nonce"), signature(schoolSignature)), Command.LE_MAX);
    }

    public static Command pay(int amountK, int day, byte[] nonce) {
        return Command.of("PAY", CLA, 0x42, 0, 0, Codec.concat(Codec.amount(amountK), Codec.u2(day),
                exact(nonce, NONCE_LEN, "nonce")), Command.LE_MAX);
    }

    public static Command getHistory() {
        return read("GET_HISTORY", 0x43, 0, 0);
    }

    /** Hạ hạn mức: chỉ cần PIN. */
    public static Command setLimit(int limitK) {
        return write("SET_LIMIT", 0x44, 0, 0, Codec.u2(limitK));
    }

    /** Nâng hạn mức: cần thêm chữ ký của trường. */
    public static Command setLimit(int limitK, byte[] schoolSignature) {
        return write("SET_LIMIT", 0x44, 0, 0, Codec.concat(Codec.u2(limitK), signature(schoolSignature)));
    }

    // ---- Dùng chung ----

    /** Lệnh thô để thử tay trong console. */
    public static Command raw(byte[] apdu) {
        return raw("THÔ", apdu);
    }

    /** Lệnh thô có tên riêng trong nhật ký. */
    public static Command raw(String name, byte[] apdu) {
        if (apdu.length < 4) {
            throw new IllegalArgumentException("APDU phải có ít nhất 4 byte: CLA INS P1 P2");
        }
        int[] h = {apdu[0] & 0xFF, apdu[1] & 0xFF, apdu[2] & 0xFF, apdu[3] & 0xFF};
        if (apdu.length == 4) {
            return Command.of(name, h[0], h[1], h[2], h[3], NONE, Command.NO_LE);
        }
        int p3 = apdu[4] & 0xFF;
        if (apdu.length == 5) {
            return Command.of(name, h[0], h[1], h[2], h[3], NONE, p3);
        }
        int extra = apdu.length - 5 - p3;
        if (p3 == 0 || extra < 0 || extra > 1) {
            throw new IllegalArgumentException("Lc = " + p3 + " không khớp số byte dữ liệu");
        }
        byte[] data = Arrays.copyOfRange(apdu, 5, 5 + p3);
        Command c = Command.of(name, h[0], h[1], h[2], h[3], data, extra == 1 ? apdu[5 + p3] & 0xFF : Command.NO_LE);
        return switch (h[1]) {
            case 0x11 -> c.secretFrom(CARD_ID_LEN);
            case 0x20, 0x21, 0x22 -> c.secretFrom(0);
            default -> c;
        };
    }

    private static Command read(String name, int ins, int p1, int p2) {
        return Command.of(name, CLA, ins, p1, p2, NONE, Command.LE_MAX);
    }

    private static Command write(String name, int ins, int p1, int p2, byte[] data) {
        return Command.of(name, CLA, ins, p1, p2, data, Command.NO_LE);
    }

    private static byte[] signature(byte[] value) {
        return exact(value, RSA_LEN, "chữ ký của trường");
    }

    private static byte[] minimal(BigInteger value) {
        return Codec.unsigned(value, (value.bitLength() + 7) / 8);
    }

    private static byte[] exact(byte[] value, int length, String what) {
        if (value.length != length) {
            throw new IllegalArgumentException(what + " phải dài " + length + " byte, đang là " + value.length);
        }
        return value;
    }
}
