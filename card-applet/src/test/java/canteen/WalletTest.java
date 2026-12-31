package canteen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.Receipt;
import canteen.api.SignedMessages;
import canteen.api.WalletEntry;
import canteen.api.WalletState;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Before;
import org.junit.Test;

/** Đợt 3: ví tiền trên thẻ. Thẻ tự kiểm số dư, hạn mức, chữ ký của trường; không tin phần mềm. */
public class WalletTest extends AppletTestBase {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private static final byte[] NONCE = Codec.unhex("01 02 03 04 05 06 07 08");

    private PublicKey cardKey;

    @Before
    public void issueCard() throws Exception {
        issue();
        assertSw(0x9000, Commands.getPublicKey());
        cardKey = KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
                new BigInteger(1, Arrays.copyOf(data, 128)),
                new BigInteger(1, Arrays.copyOfRange(data, 128, data.length))));
    }

    private void pin() {
        assertSw(0x9000, verify("123456"));
    }

    private static Command topUp(PrivateKey key, byte[] cardId, int amount, int counter) throws Exception {
        int day = Codec.toDays(TODAY);
        return Commands.topUp(amount, day, counter, NONCE, sign(key, SignedMessages.topUp(cardId, amount, day, counter)));
    }

    private Receipt load(int amount) throws Exception {
        pin();
        assertSw(0x9000, topUp(school.getPrivate(), ID, amount, status().counter()));
        return Receipt.parse(true, amount, TODAY, NONCE, data);
    }

    private static Command pay(int amount, LocalDate day) {
        return Commands.pay(amount, Codec.toDays(day), NONCE);
    }

    private Receipt spend(int amount, LocalDate day) {
        pin();
        assertSw(0x9000, pay(amount, day));
        return Receipt.parse(false, amount, day, NONCE, data);
    }

    private WalletState wallet() {
        pin();
        assertSw(0x9000, Commands.getBalance());
        return WalletState.parse(data);
    }

    private List<WalletEntry> history() {
        pin();
        assertSw(0x9000, Commands.getHistory());
        return WalletEntry.parse(data);
    }

    private boolean genuine(Receipt r) throws Exception {
        Signature s = Signature.getInstance("SHA1withRSA");
        s.initVerify(cardKey);
        s.update(r.signedBytes(ID));
        return s.verify(r.signature());
    }

    // ---- Nạp tiền ----

    @Test
    public void viMoiTrongHanMucMacDinh() {
        assertEquals(new WalletState(0, 0, 100, Codec.DAY_ZERO, 0), wallet());
        assertTrue(history().isEmpty());
    }

    @Test
    public void napTienCoChuKyTruong() throws Exception {
        Receipt r = load(200);
        assertEquals(200, r.balance());
        assertEquals(1, r.counter());
        assertTrue("biên nhận đúng chữ ký của thẻ", genuine(r));
        assertFalse("sửa số tiền là lộ", genuine(new Receipt(true, 300, r.balance(), r.counter(), r.day(), r.nonce(),
                r.signature())));
        assertFalse("biên nhận nạp không đem làm biên nhận trả được", genuine(new Receipt(false, 200, r.balance(),
                r.counter(), r.day(), r.nonce(), r.signature())));
        assertSw("giao dịch xong phải nhập lại PIN", 0x6982, Commands.getBalance());
        assertEquals(new WalletState(200, 0, 100, Codec.DAY_ZERO, 1), wallet());
        assertEquals(List.of(new WalletEntry(true, 200, 200, 1, TODAY)), history());
    }

    @Test
    public void khongTuNapTienDuoc() throws Exception {
        Command signed = topUp(school.getPrivate(), ID, 200, 0);
        assertSw("có lệnh của trường mà chưa có PIN", 0x6982, signed);
        pin();
        assertSw("có PIN mà không có chữ ký", 0x9404, Commands.topUp(200, 9832, 0, NONCE, new byte[128]));
        assertSw("tự ký bằng khóa khác", 0x9404, topUp(newKeys(1024).getPrivate(), ID, 200, 0));
        assertSw("lệnh nạp của thẻ khác", 0x9404, topUp(school.getPrivate(), new byte[8], 200, 0));
        byte[] more = signed.toBytes();
        more[6] = (byte) 0xFF;   // sửa số tiền sau khi trường đã ký
        assertSw(0x9404, more);
        assertSw(0x6700, Codec.unhex("80 41 00 00 0E" + " 00".repeat(14) + " 00"));
        assertEquals(0, wallet().balance());
        assertEquals(0, status().counter());
    }

    @Test
    public void phatLaiLenhNapCu() throws Exception {
        pin();
        Command first = topUp(school.getPrivate(), ID, 200, 0);
        assertSw(0x9000, first);
        pin();
        assertSw("lệnh thật nhưng cũ", 0x9405, first);
        assertSw("trường ký trước cho counter tương lai cũng không nhận", 0x9405,
                topUp(school.getPrivate(), ID, 200, 5));
        assertEquals(200, wallet().balance());
        assertEquals(1, history().size());
    }

    @Test
    public void khongVuotTranVi() throws Exception {
        load(4900);
        pin();
        assertSw(0x9402, topUp(school.getPrivate(), ID, 101, 1));
        assertEquals(4900, wallet().balance());
        assertEquals(5000, load(100).balance());
        pin();
        assertSw(0x9402, topUp(school.getPrivate(), ID, 1, 2));
        assertSw(0x6A80, Codec.unhex("80 41 00 00 8E 13 89 26 68 00 02" + " 00".repeat(136) + " 00"));
    }

    // ---- Thanh toán ----

    @Test
    public void traTien() throws Exception {
        load(200);
        assertSw("chưa nhập PIN", 0x6982, pay(25, TODAY));
        Receipt r = spend(25, TODAY);
        assertEquals(175, r.balance());
        assertEquals(2, r.counter());
        assertTrue(genuine(r));
        assertSw("trừ xong phải nhập lại PIN", 0x6982, pay(25, TODAY));
        assertEquals(new WalletState(175, 25, 100, TODAY, 2), wallet());
        assertEquals(new WalletEntry(false, 25, 175, 2, TODAY), history().get(0));
        powerCycle();
        assertEquals("rút thẻ không mất tiền", 175, wallet().balance());
    }

    @Test
    public void khongDuSoDuHoacVuotHanMuc() throws Exception {
        load(60);
        pin();
        assertSw(0x9401, pay(61, TODAY));
        assertSw("bị từ chối thì phiên PIN còn, bớt món rồi trả lại được", 0x9000, pay(60, TODAY));
        load(500);
        pin();
        assertSw("đã chi 60, hạn mức 100", 0x9403, pay(41, TODAY));
        assertSw(0x9000, pay(40, TODAY));
        pin();
        assertSw(0x9403, pay(1, TODAY));
        WalletState w = wallet();
        assertEquals(460, w.balance());
        assertEquals(100, w.spent());
        assertEquals(0, w.payableOn(TODAY));
        assertEquals(100, w.payableOn(TODAY.plusDays(1)));
    }

    @Test
    public void soTienVaNgayKhongHopLe() throws Exception {
        load(500);
        pin();
        for (String amount : new String[] {"00 00", "FF FF", "80 00", "13 89", "7F FF"}) {
            assertSw(0x6A80, Codec.unhex("80 42 00 00 0C " + amount + " 26 68" + " 01".repeat(8) + " 00"));
        }
        assertSw("ngày âm", 0x6A80, Commands.raw(Codec.unhex("80 42 00 00 0C 00 01 80 00" + " 01".repeat(8) + " 00")));
        assertSw(0x6700, Codec.unhex("80 42 00 00 0B 00 01 26 68" + " 01".repeat(7) + " 00"));
        assertSw(0x6A86, Codec.unhex("80 42 01 00 0C 00 01 26 68" + " 01".repeat(8) + " 00"));
        assertEquals(500, wallet().balance());
        assertEquals(1, status().counter());
    }

    @Test
    public void sangNgayMoiTinhLaiVanLuiDongHoThiKhong() throws Exception {
        load(500);
        spend(100, TODAY);
        pin();
        assertSw(0x9403, pay(1, TODAY));
        assertSw("vặn lùi đồng hồ không được thêm hạn mức", 0x9403, pay(1, TODAY.minusDays(1)));
        assertSw(0x9000, pay(70, TODAY.plusDays(1)));
        assertEquals(new WalletState(330, 70, 100, TODAY.plusDays(1), 3), wallet());
        assertSw(0x9403, pay(31, TODAY));
        assertSw(0x9000, pay(30, TODAY));
        assertEquals("ngày gần nhất không lùi", TODAY.plusDays(1), wallet().lastDay());
        assertEquals("lịch sử ghi đúng ngày máy POS gửi", TODAY, history().get(0).day());
    }

    // ---- Lịch sử ----

    @Test
    public void lichSuGiuMuoiGiaoDichMoiNhat() throws Exception {
        load(500);
        for (int i = 1; i <= 12; i++) {
            spend(i, TODAY.plusDays(i));
        }
        List<WalletEntry> all = history();
        assertEquals(10, all.size());
        int balance = 500 - 12 * 13 / 2;
        for (int i = 0; i < 10; i++) {
            int amount = 12 - i;
            assertEquals(new WalletEntry(false, amount, balance, amount + 1, TODAY.plusDays(amount)), all.get(i));
            balance += amount;
        }
    }

    // ---- Hạn mức ----

    @Test
    public void haHanMucTuDoNangPhaiCoChuKy() throws Exception {
        assertSw(0x6982, Commands.setLimit(50));
        pin();
        assertSw(0x9000, Commands.setLimit(50));
        assertSw("đặt lại đúng mức cũ", 0x9000, Commands.setLimit(50));
        assertSw("tự nâng lại", 0x9404, Commands.setLimit(51));
        assertSw(0x6A80, Commands.setLimit(5001));
        assertSw(0x6A80, Codec.unhex("80 44 00 00 02 FF FF"));
        assertSw(0x6700, Codec.unhex("80 44 00 00 03 00 01 00"));
        assertEquals(50, wallet().limit());
        assertEquals("tự hạ thì không tốn counter", 0, status().counter());

        Command raise = raise(300, 0);
        assertSw("phiên PIN vẫn mở", 0x9000, raise);
        assertEquals(300, wallet().limit());
        assertEquals(1, status().counter());
        assertSw(0x9000, Commands.setLimit(20));
        assertSw("gửi lại lệnh nâng cũ", 0x9404, raise);
        assertEquals(20, wallet().limit());
        assertSw(0x9000, Commands.setLimit(0));
        load(10);
        pin();
        assertSw("hạn mức 0 là khóa chi tiêu", 0x9403, pay(1, TODAY));
    }

    private static Command raise(int limit, int counter) throws Exception {
        return Commands.setLimit(limit, sign(school.getPrivate(), SignedMessages.raiseLimit(ID, limit, counter)));
    }

    /** Một máy bán hàng để sai đồng hồ, thẻ ghi ngày ở tương lai: trường ký lại hạn mức là dùng tiếp được. */
    @Test
    public void truongCuuTheBiGhiNgayTuongLai() throws Exception {
        load(500);
        spend(100, TODAY.plusYears(10));
        pin();
        assertSw(0x9403, pay(1, TODAY));
        assertSw(0x9000, raise(100, 2));
        assertEquals(new WalletState(400, 0, 100, Codec.DAY_ZERO, 3), wallet());
        assertEquals(390, spend(10, TODAY).balance());
    }

    // ---- Cất trên thẻ ----

    @Test
    public void viVaLichSuDaMaHoa() throws Exception {
        load(200);
        spend(25, TODAY);
        powerCycle();
        assertSw(0x9000, Commands.readRawWallet());
        byte[] raw = data;
        assertEquals(192, raw.length);
        assertEquals(Codec.hex(this.<byte[]>inside("wallet")), Codec.hex(Arrays.copyOf(raw, 32)));

        // Tính lại bằng thư viện của Java
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(this.<byte[]>inside("pinSalt"));
        byte[] kek = Arrays.copyOf(sha.digest("123456".getBytes(StandardCharsets.US_ASCII)), 16);
        byte[] dek = decrypt("ECB", kek, null, inside("pinWrap"));
        byte[] plain = decrypt("CBC", dek, Arrays.copyOf(raw, 16), Arrays.copyOfRange(raw, 16, 32));
        assertEquals("00 AF 00 19 00 64 26 68" + " 00".repeat(8), Codec.hex(plain));
        byte[] entries = decrypt("ECB", dek, null, Arrays.copyOfRange(raw, 32, 64));
        assertEquals("54 00 C8 00 C8 00 01 26 68" + " 00".repeat(7) + " 50 00 19 00 AF 00 02 26 68" + " 00".repeat(7),
                Codec.hex(entries));
    }

    private static byte[] decrypt(String mode, byte[] key, byte[] iv, byte[] input) throws Exception {
        Cipher c = Cipher.getInstance("AES/" + mode + "/NoPadding");
        SecretKeySpec k = new SecretKeySpec(key, "AES");
        if (iv == null) {
            c.init(Cipher.DECRYPT_MODE, k);
        } else {
            c.init(Cipher.DECRYPT_MODE, k, new IvParameterSpec(iv));
        }
        return c.doFinal(input);
    }

    @Test
    public void cungSoDuMaHoaRaKhacNhau() throws Exception {
        load(100);
        byte[] before = this.<byte[]>inside("wallet").clone();
        spend(10, TODAY);
        load(10);
        pin();
        assertSw(0x9000, raise(100, 3));   // đưa ví về y hệt lúc đầu: số dư 100, đã chi 0
        assertEquals(100, wallet().balance());
        byte[] after = inside("wallet");
        assertFalse(Arrays.equals(Arrays.copyOfRange(before, 16, 32), Arrays.copyOfRange(after, 16, 32)));
    }

    @Test
    public void ramSachSauMoiLenhVi() throws Exception {
        byte[] ram = inside("ram");
        byte[] clean = new byte[256];
        load(200);
        assertArrayEquals(clean, ram);
        spend(10, TODAY);
        assertArrayEquals(clean, ram);
        pin();
        for (Command c : new Command[] {Commands.getBalance(), Commands.getHistory(), Commands.setLimit(90)}) {
            assertSw(0x9000, c);
            assertArrayEquals(c.name(), clean, ram);
        }
        assertSw(0x9401, pay(191, TODAY));
        assertArrayEquals("bị từ chối cũng phải xóa", clean, ram);
        assertSw(0x9403, pay(90, TODAY));
        assertArrayEquals(clean, ram);
        assertSw(0x9404, Commands.setLimit(91));
        assertArrayEquals(clean, ram);
    }

    // ---- Gắn với các phần khác của thẻ ----

    @Test
    public void doiPinMoKhoaTienConNguyen() throws Exception {
        load(200);
        assertSw(0x9000, Commands.changePin("123456".toCharArray(), "654321".toCharArray()));
        assertSw(0x9000, verify("654321"));
        assertSw(0x9000, Commands.getBalance());
        assertEquals(200, WalletState.parse(data).balance());
        for (int i = 0; i < 3; i++) {
            send(verify("000000"));
        }
        assertEquals(CardState.PIN_BLOCKED, status().state());
        assertSw("khóa PIN thì không trừ tiền được", 0x6983, pay(1, TODAY));
        assertSw(0x9000, Commands.unblockPin("87654321".toCharArray(), "123456".toCharArray()));
        assertEquals(190, spend(10, TODAY).balance());
    }

    @Test
    public void theTrangVaTheVoHieu() throws Exception {
        Command[] all = {Commands.getBalance(), Commands.getHistory(), Commands.setLimit(1),
            pay(1, TODAY), topUp(school.getPrivate(), ID, 1, 1)};
        load(200);
        pin();
        assertSw(0x9000, terminate(ID, 1));
        for (Command c : all) {
            assertSw("vô hiệu: " + c.name(), 0x6985, c);
        }
        insertBlankCard();
        for (Command c : all) {
            assertSw("trắng: " + c.name(), 0x6985, c);
        }
        assertSw(0x6985, Commands.readRawWallet());
        assertSw(0x9000, init());
        assertSw(0x9000, init());
        assertSw(0x6985, Commands.getBalance());
    }

    /** Counter hết chỗ thì từ chối, không được quay về số âm. */
    @Test
    public void counterDenGioiHan() throws Exception {
        load(200);
        Field f = CanteenApplet.class.getDeclaredField("counter");
        f.setAccessible(true);
        java.lang.reflect.Method getApplet = runtime.getClass().getDeclaredMethod("getApplet", javacard.framework.AID.class);
        getApplet.setAccessible(true);
        f.set(getApplet.invoke(runtime, APPLET), (short) 32767);
        pin();
        assertSw(0x6985, pay(10, TODAY));
        assertSw(0x6985, raise(500, 32767));
        assertEquals(200, wallet().balance());
        assertEquals(1, history().size());
    }
}
