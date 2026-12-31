package canteen.api;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/** Ghim từng byte của bảng APDU: ai lỡ sửa lệch quy ước thì test này đỏ ngay. */
public class ContractTest {

    private static final byte[] ID = Codec.unhex("00 00 00 00 00 00 03 E9");
    private static final byte[] SIG = new byte[128];
    private static final byte[] NONCE = Codec.unhex("01 02 03 04 05 06 07 08");
    private static final ProfileRecord AN = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.of(2028, 9, 30));

    private static void assertBytes(String expected, Command command) {
        assertEquals(expected, Codec.hex(command.toBytes()));
    }

    @Test
    public void lenhVongDoiThe() {
        assertBytes("00 A4 04 00 09 F0 43 41 4E 54 45 45 4E 01", Commands.select());
        assertBytes("80 10 00 00 00", Commands.getStatus());
        assertBytes("80 11 00 00 16 00 00 00 00 00 00 03 E9 31 32 33 34 35 36 38 37 36 35 34 33 32 31",
                Commands.issueInit(ID, "123456".toCharArray(), "87654321".toCharArray()));
        assertBytes("80 13 00 00 00", Commands.getPublicKey());
        assertBytes("80 14 00 00", Commands.issueFinish());
        assertEquals(5 + 128, Commands.terminate(SIG).toBytes().length);
    }

    @Test
    public void lenhPinVaVi() {
        assertBytes("80 20 00 00 06 31 32 33 34 35 36", Commands.verifyPin("123456".toCharArray()));
        assertBytes("80 21 00 00 0C 31 32 33 34 35 36 36 35 34 33 32 31",
                Commands.changePin("123456".toCharArray(), "654321".toCharArray()));
        assertEquals(0x0E, Commands.unblockPin("87654321".toCharArray(), "111111".toCharArray()).toBytes()[4]);
        // 25.000 đ ngày 02/12/2026
        assertBytes("80 42 00 00 0C 00 19 26 68 01 02 03 04 05 06 07 08 00",
                Commands.pay(Codec.toThousands(25_000), Codec.toDays(LocalDate.of(2026, 12, 2)), NONCE));
        assertEquals((byte) 0x8E, Commands.topUp(200, 9832, 0, NONCE, SIG).toBytes()[4]);
    }

    @Test
    public void lenhDuLieu() {
        assertEquals(0x70, Commands.writeProfile(AN).toBytes()[4]);
        assertEquals("hồ sơ + chữ ký vẫn vừa một APDU", (byte) 240, Commands.writeProfile(AN, SIG).toBytes()[4]);
        assertBytes("80 31 02 1E 00", Commands.readPhotoBlock(30));
        assertBytes("80 F1 01 00 00", Commands.readRawProfile());
        assertBytes("80 F1 02 1E 00", Commands.readRawPhotoBlock(30));
        assertBytes("80 F1 03 00 00", Commands.readRawWallet());
        assertBytes("80 32 00 00 0A 30 39 31 32 33 34 35 36 37 38", Commands.setPhone("0912345678"));
        assertBytes("80 50 00 00 10" + " 07".repeat(16) + " 00", Commands.internalAuth(Codec.unhex("07".repeat(16))));
        assertThrows(IllegalArgumentException.class, () -> Commands.writePhotoBlock(35, new byte[16]));
        assertThrows(IllegalArgumentException.class, () -> Commands.writePhotoBlock(0, new byte[17]));
    }

    @Test
    public void khoaCongKhaiDai131Byte() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(1024);
        RSAPublicKey key = (RSAPublicKey) g.generateKeyPair().getPublic();
        byte[] apdu = Commands.setSchoolKey(key).toBytes();
        assertEquals((byte) 131, apdu[4]);
        assertEquals(key.getModulus(), new BigInteger(1, Arrays.copyOfRange(apdu, 5, 133)));
        assertEquals(key.getPublicExponent(), new BigInteger(1, Arrays.copyOfRange(apdu, 133, 136)));
    }

    @Test
    public void nhatKyChePinVaPuk() {
        Command init = Commands.issueInit(ID, "123456".toCharArray(), "87654321".toCharArray());
        assertEquals("80 11 00 00 16 00 00 00 00 00 00 03 E9 ** ** ** ** ** ** ** ** ** ** ** ** ** **",
                init.toLogString());
        assertFalse(init.toString().contains("31 32"));
        assertEquals("80 20 00 00 06 ** ** ** ** ** **", Commands.verifyPin("123456".toCharArray()).toLogString());
        init.wipeSecret();
        assertBytes("80 11 00 00 16 00 00 00 00 00 00 03 E9" + " 00".repeat(14), init);
    }

    @Test
    public void tuChoiDuLieuSai() {
        assertThrows(IllegalArgumentException.class, () -> Commands.verifyPin("12345".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> Commands.verifyPin("12a456".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> Commands.pay(0, 9832, NONCE));
        assertThrows(IllegalArgumentException.class, () -> Commands.pay(32768, 9832, NONCE));
        assertThrows(IllegalArgumentException.class, () -> Codec.toThousands(25_500));
        assertThrows(IllegalArgumentException.class, () -> Commands.terminate(new byte[127]));
        assertThrows(IllegalArgumentException.class, () -> Commands.setPhone("09123456789"));
        assertThrows(IllegalArgumentException.class, () -> Commands.setPhone("09123x5678"));
    }

    @Test
    public void ngayVaTien() {
        assertEquals("26 68", Codec.hex(Codec.u2(Codec.toDays(LocalDate.of(2026, 12, 2)))));
        assertEquals(LocalDate.of(2026, 12, 2), Codec.fromDays(9832));
        assertEquals("ngày xa nhất kiểu short chứa được", LocalDate.of(2089, 9, 17), Codec.fromDays(Codec.SHORT_MAX));
        assertEquals(25, Codec.toThousands(25_000));
    }

    @Test
    public void hoSo112ByteDocLaiKhongDoi() {
        byte[] bytes = AN.toBytes();
        assertEquals(112, bytes.length);
        assertEquals(0, bytes.length % 16);
        assertEquals(AN, ProfileRecord.parse(bytes));
        assertThrows("họ tên quá 48 byte", IllegalArgumentException.class, () -> new ProfileRecord("1",
                "ễ".repeat(17), AN.birthDate(), "", "", "", AN.type(), AN.expiry()).toBytes());
    }

    /** Chữ chép từ vài phần mềm có dấu tách rời: "ễ" thành ba ký tự, dài hơn và không khớp khi so sánh. */
    @Test
    public void chuCoDauTachRoiDuocGopLai() {
        String apart = java.text.Normalizer.normalize(AN.fullName(), java.text.Normalizer.Form.NFD);
        assertFalse(apart.equals(AN.fullName()));
        ProfileRecord typed = new ProfileRecord(AN.studentId(), apart, AN.birthDate(), AN.className(),
                AN.faculty(), AN.phone(), AN.type(), AN.expiry());
        assertArrayEquals(AN.toBytes(), typed.toBytes());
    }

    @Test
    public void thongDiepKy() {
        assertEquals("58 00 00 00 00 00 00 03 E9 00 05", Codec.hex(SignedMessages.terminate(ID, 5)));
        assertEquals("41 00 00 00 00 00 00 03 E9 01 02 03 04 05 06 07 08",
                Codec.hex(SignedMessages.cardAuth(ID, NONCE)));
        assertEquals("48 00 00 00 00 00 00 03 E9 00 05 " + Codec.hex(AN.toBytes()),
                Codec.hex(SignedMessages.updateProfile(ID, 5, AN)));
        assertEquals("4E 00 00 00 00 00 00 03 E9 00 C8 26 68 00 05",
                Codec.hex(SignedMessages.topUp(ID, 200, 9832, 5)));
        assertEquals("50 00 00 00 00 00 00 03 E9 00 19 00 AF 00 06 26 68 01 02 03 04 05 06 07 08",
                Codec.hex(SignedMessages.receipt(false, ID, 25, 175, 6, 9832, NONCE)));
    }

    @Test
    public void trangThaiThe() {
        CardStatus s = CardStatus.parse(Codec.unhex("10 01 03 02 05 00 07 1C 20 00 00 00 00 00 00 03 E9"));
        assertEquals(new CardStatus(0x10, CardState.ACTIVE, 3, 2, 5, 7, 7200, "00000000000003E9"), s);
        assertThrows(IllegalArgumentException.class, () -> CardStatus.parse(new byte[16]));
        assertThrows(IllegalArgumentException.class, () -> CardStatus.parse(Codec.unhex("10 09" + " 00".repeat(15))));
    }

    @Test
    public void loiTuTheThanhNgoaiLe() {
        CardOpException wrong = new CardOpException("VERIFY_PIN", 0x63C2);
        assertEquals(CardOpException.Kind.WRONG_PIN, wrong.kind());
        assertEquals(2, wrong.triesLeft());
        assertTrue(wrong.getMessage().contains("còn 2 lần"));
        assertEquals(CardOpException.Kind.BAD_SIGNATURE, new CardOpException("TOPUP", 0x9404).kind());
        assertEquals(CardOpException.Kind.OTHER, new CardOpException("X", 0x6F00).kind());
    }

    @Test
    public void lenhTho() {
        assertBytes("80 10 00 00", Commands.raw(Codec.unhex("80100000")));
        assertBytes("80 10 00 00 11", Commands.raw(Codec.unhex("8010000011")));
        assertBytes("80 20 00 00 02 31 32 00", Commands.raw(Codec.unhex("80200000 02 3132 00")));
        assertEquals("gõ tay lệnh PIN cũng bị che", "80 20 00 00 02 ** **",
                Commands.raw(Codec.unhex("80200000023132")).toLogString());
        assertThrows(IllegalArgumentException.class, () -> Commands.raw(Codec.unhex("802000000331")));
        assertThrows(IllegalArgumentException.class, () -> Commands.raw(new byte[3]));
    }

    /** Bảng trong docs/APDU.md và code phải cùng mã INS. */
    @Test
    public void taiLieuKhopVoiCode() throws IOException {
        Map<String, String> code = new LinkedHashMap<>();
        char[] pin = "123456".toCharArray();
        char[] puk = "87654321".toCharArray();
        for (Command c : List.of(Commands.getStatus(), Commands.issueInit(ID, pin, puk), Commands.getPublicKey(),
                Commands.issueFinish(), Commands.terminate(SIG), Commands.verifyPin(pin), Commands.changePin(pin, pin),
                Commands.unblockPin(puk, pin), Commands.logout(), Commands.writeProfile(AN), Commands.readProfile(),
                Commands.setPhone("0912345678"), Commands.getBalance(), Commands.topUp(1, 1, 1, NONCE, SIG),
                Commands.pay(1, 1, NONCE), Commands.getHistory(), Commands.setLimit(1),
                Commands.internalAuth(new byte[16]), Commands.readRawProfile())) {
            code.put(c.name().split(" ")[0], String.format("%02X", c.toBytes()[1]));
        }
        code.put("SET_SCHOOL_KEY", "12");
        Map<String, String> docs = new LinkedHashMap<>();
        Matcher row = Pattern.compile("(?m)^\\| `([0-9A-F]{2})` \\| ([A-Z_]+) ")
                .matcher(Files.readString(Path.of("../docs/APDU.md")));
        while (row.find()) {
            docs.put(row.group(2), row.group(1));
        }
        assertEquals(new java.util.TreeMap<>(code), new java.util.TreeMap<>(docs));
        assertTrue("phiên bản ở đầu tài liệu", Files.readString(Path.of("../docs/APDU.md"))
                .contains(String.format("(byte `%02X`)", Commands.PROTOCOL_VERSION)));
    }

    @Test
    public void aidDungQuyTac() {
        assertArrayEquals("5 byte đầu (RID) của applet và package phải giống nhau",
                Arrays.copyOf(Commands.PACKAGE_AID, 5), Arrays.copyOf(Commands.APPLET_AID, 5));
        assertTrue(Commands.APPLET_AID.length >= 5 && Commands.APPLET_AID.length <= 16);
        assertEquals("F = AID tự đặt, không cần đăng ký", 0xF0, Commands.APPLET_AID[0] & 0xF0);
    }
}
