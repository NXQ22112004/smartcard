package canteen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.SignedMessages;
import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.base.SimulatorRuntime;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javacard.framework.AID;
import javacard.framework.OwnerPIN;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** Chạy applet thật trên jCardSim, gửi byte APDU như phần mềm sẽ gửi. */
public class CanteenAppletTest {

    private static final byte[] ID = Codec.unhex("00 00 00 00 00 00 03 E9");
    private static final AID APPLET = new AID(Commands.APPLET_AID, (short) 0, (byte) 9);
    private static KeyPair school;

    private SimulatorRuntime runtime;
    private Simulator chip;
    private byte[] data;

    @BeforeClass
    public static void createSchoolKey() throws Exception {
        school = newKeys(1024);
    }

    private static KeyPair newKeys(int bits) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(bits);
        return g.generateKeyPair();
    }

    @Before
    public void insertBlankCard() {
        runtime = new SimulatorRuntime();
        chip = new Simulator(runtime);
        byte[] parameters = Commands.installParameters();
        chip.installApplet(APPLET, CanteenApplet.class, parameters, (short) 0, (byte) parameters.length);
        assertSw(0x9000, Commands.select());
    }

    // ---- Tiện ích ----

    private int send(byte[] apdu) {
        byte[] r = chip.transmitCommand(apdu);
        data = Arrays.copyOf(r, r.length - 2);
        return (r[r.length - 2] & 0xFF) << 8 | r[r.length - 1] & 0xFF;
    }

    private int send(Command c) {
        return send(c.toBytes());
    }

    private void assertSw(int expected, Command c) {
        assertSw(expected, c.toBytes());
    }

    private void assertSw(int expected, byte[] apdu) {
        assertEquals(Codec.hex(apdu), String.format("%04X", expected), String.format("%04X", send(apdu)));
    }

    private CardStatus status() {
        assertSw(0x9000, Commands.getStatus());
        return CardStatus.parse(data);
    }

    private static Command init() {
        return Commands.issueInit(ID, "123456".toCharArray(), "87654321".toCharArray());
    }

    private static Command schoolKey() {
        return Commands.setSchoolKey((RSAPublicKey) school.getPublic());
    }

    private static byte[] sign(PrivateKey key, byte[] message) throws Exception {
        Signature s = Signature.getInstance("SHA1withRSA");
        s.initSign(key);
        s.update(message);
        return s.sign();
    }

    private static Command terminate(byte[] id, int counter) throws Exception {
        return Commands.terminate(sign(school.getPrivate(), SignedMessages.terminate(id, counter)));
    }

    private void issue() {
        assertSw(0x9000, init());
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, Commands.issueFinish());
    }

    /** Rút thẻ ra rồi cắm lại. */
    private void powerCycle() {
        chip.reset();
        assertSw(0x9000, Commands.select());
    }

    private OwnerPIN pinObject(String field) throws Exception {
        Method getApplet = SimulatorRuntime.class.getDeclaredMethod("getApplet", AID.class);
        getApplet.setAccessible(true);
        Field f = CanteenApplet.class.getDeclaredField(field);
        f.setAccessible(true);
        return (OwnerPIN) f.get(getApplet.invoke(runtime, APPLET));
    }

    // ---- Vòng đời ----

    @Test
    public void theTrang() {
        assertEquals(new CardStatus(0x10, CardState.BLANK, 0, 3, 5, 0, 0, "0000000000000000"), status());
    }

    @Test
    public void phatHanhDuCacBuoc() {
        issue();
        assertEquals(new CardStatus(0x10, CardState.ACTIVE, 3, 3, 5, 0, 0, "00000000000003E9"), status());
        powerCycle();
        assertEquals("rút thẻ không mất dữ liệu", CardState.ACTIVE, status().state());
    }

    @Test
    public void daPhatHanhThiTuChoiMoiLenhPhatHanh() {
        issue();
        assertSw(0x6985, init());
        assertSw(0x6985, schoolKey());
        assertSw(0x6985, Commands.issueFinish());
        assertEquals("mã thẻ giữ nguyên", "00000000000003E9", status().cardId());
    }

    @Test
    public void phaiDungThuTu() {
        assertSw(0x6985, Commands.issueFinish());
        assertSw(0x6985, schoolKey());
        assertSw(0x6985, Commands.getPublicKey());
        assertSw(0x9000, init());
        assertSw(0x6985, Commands.issueFinish());
        assertEquals(CardState.BLANK, status().state());
    }

    @Test
    public void rutTheGiuaChungThiLamTiepHoacLamLai() {
        assertSw(0x9000, init());
        powerCycle();
        assertTrue(status().hasStep(CardStatus.STEP_INIT));
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, init());
        assertEquals("làm lại INIT thì phải nạp lại khóa trường", CardStatus.STEP_INIT, status().steps());
        assertSw(0x6985, Commands.issueFinish());
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, Commands.issueFinish());
    }

    @Test
    public void voHieuBangChuKyTruong() throws Exception {
        assertSw(0x6985, terminate(ID, 0));
        issue();
        assertSw(0x9000, terminate(ID, 0));
        assertEquals(CardState.TERMINATED, status().state());
        powerCycle();
        assertEquals(CardState.TERMINATED, status().state());
        assertSw(0x6985, terminate(ID, 0));
        assertSw(0x6985, init());
    }

    @Test
    public void chuKyGiaBiTuChoi() throws Exception {
        issue();
        KeyPair attacker = newKeys(1024);
        byte[] message = SignedMessages.terminate(ID, 0);
        assertSw(0x9404, Commands.terminate(new byte[128]));
        assertSw(0x9404, Commands.terminate(sign(attacker.getPrivate(), message)));
        assertSw(0x9404, terminate(Codec.unhex("00 00 00 00 00 00 03 EA"), 0));
        assertSw(0x9404, terminate(ID, 1));
        assertSw("chữ ký cho lệnh khác", SignedMessages.raiseLimit(ID, 0, 0));
        assertEquals(CardState.ACTIVE, status().state());
    }

    private void assertSw(String why, byte[] otherMessage) throws Exception {
        assertEquals(why, 0x9404, send(Commands.terminate(sign(school.getPrivate(), otherMessage))));
    }

    @Test
    public void trangThaiKhoaSuyRaTuBoDem() throws Exception {
        issue();
        byte[] wrong = "000000".getBytes();
        for (int i = 0; i < 3; i++) {
            pinObject("pin").check(wrong, (short) 0, (byte) 6);
        }
        assertEquals(CardState.PIN_BLOCKED, status().state());
        assertEquals(0, status().pinTries());
        powerCycle();
        assertEquals(CardState.PIN_BLOCKED, status().state());
        for (int i = 0; i < 5; i++) {
            pinObject("puk").check("00000000".getBytes(), (short) 0, (byte) 8);
        }
        assertEquals("sai PUK 5 lần thì vô hiệu", CardState.TERMINATED, status().state());
    }

    @Test
    public void pinVaPukLuuDungGiaTri() throws Exception {
        issue();
        assertTrue(pinObject("pin").check("123456".getBytes(), (short) 0, (byte) 6));
        assertTrue(pinObject("puk").check("87654321".getBytes(), (short) 0, (byte) 8));
        powerCycle();
        assertTrue("rút thẻ thì phải nhập lại PIN", !pinObject("pin").isValidated());
    }

    // ---- Khóa RSA ----

    @Test
    public void khoaCuaTheHopLeVaKhacNhau() throws Exception {
        Set<BigInteger> seen = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            assertSw(0x9000, init());
            assertSw(0x9000, Commands.getPublicKey());
            assertEquals(131, data.length);
            BigInteger n = new BigInteger(1, Arrays.copyOf(data, 128));
            BigInteger e = new BigInteger(1, Arrays.copyOfRange(data, 128, data.length));
            KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e));
            assertEquals(1024, n.bitLength());
            assertEquals(BigInteger.valueOf(65537), e);
            assertTrue("mỗi lần phát hành một khóa mới", seen.add(n));
        }
    }

    // ---- Lệnh sai ----

    @Test
    public void saiDinhDang() {
        byte[] ok = init().toBytes();
        assertSw(0x6700, Codec.unhex("80 11 00 00 15" + " 31".repeat(21)));
        assertSw(0x6700, Codec.unhex("80 11 00 00 17" + " 31".repeat(23)));
        assertSw(0x6700, Codec.unhex("80 11 00 00"));
        byte[] letter = ok.clone();
        letter[13] = 'A';
        assertSw(0x6A80, letter);
        byte[] pukLetter = ok.clone();
        pukLetter[26] = '/';
        assertSw(0x6A80, pukLetter);
        assertSw(0x6E00, Codec.unhex("90 10 00 00 00"));
        assertSw(0x6E00, Codec.unhex("00 10 00 00 00"));
        for (int ins : new int[] {0x10, 0x11, 0x13, 0x14}) {
            byte[] p2 = ins == 0x11 ? ok.clone() : new byte[] {(byte) 0x80, (byte) ins, 0, 1};
            p2[3] = 1;
            assertSw(0x6A86, p2);
        }
        assertEquals("lệnh sai không làm thẻ đổi trạng thái", 0, status().steps());
    }

    @Test
    public void khoaTruongSaiDoDai() {
        assertSw(0x9000, init());
        assertSw(0x6700, Codec.unhex("80 12 00 00 80" + " FF".repeat(128)));
        assertSw(0x6700, Codec.unhex("80 12 00 00 85" + " FF".repeat(133)));
        assertEquals(CardStatus.STEP_INIT, status().steps());
    }

    /** Quét toàn bộ 256 mã INS trên thẻ trắng và thẻ đã phát hành: không được có lỗi 6F00. */
    @Test
    public void quetMoiMaLenh() {
        for (int round = 0; round < 2; round++) {
            for (int ins = 0; ins < 256; ins++) {
                if (ins == 0x11 || ins == 0x12) {
                    continue;
                }
                for (String tail : new String[] {"", " 00", " 01 00", " FF" + " 00".repeat(255)}) {
                    int sw = send(Codec.unhex(String.format("80 %02X 00 00", ins) + tail));
                    assertTrue(String.format("INS %02X trả %04X", ins, sw), sw != 0x6F00);
                }
            }
            if (round == 0) {
                assertEquals(CardState.BLANK, status().state());
                issue();
            }
        }
        assertEquals(CardState.ACTIVE, status().state());
    }

    // ---- Môi trường ----

    /**
     * JCIDE thường nối kiểu T=0, thẻ JCOP thật thường nối kiểu T=1. jCardSim luôn đưa cả gói một lần,
     * nên vòng lặp nhận từng mảnh trong receive() phải thử trên cref hoặc JCIDE.
     */
    @Test
    public void chayDuocVoiCaHaiGiaoThuc() {
        for (String protocol : new String[] {"T=0", "T=1"}) {
            insertBlankCard();
            chip.changeProtocol(protocol);
            assertSw(0x9000, Commands.select());
            issue();
            assertEquals(protocol, CardState.ACTIVE, status().state());
        }
    }

    @Test
    public void ramDuocXoaSauKhiDatPin() throws Exception {
        assertSw(0x9000, init());
        Field f = CanteenApplet.class.getDeclaredField("ram");
        f.setAccessible(true);
        Method getApplet = SimulatorRuntime.class.getDeclaredMethod("getApplet", AID.class);
        getApplet.setAccessible(true);
        byte[] ram = (byte[]) f.get(getApplet.invoke(runtime, APPLET));
        assertTrue("PIN/PUK không còn trong RAM", Codec.hex(ram).replaceAll("[ 0]", "").isEmpty());
    }
}
