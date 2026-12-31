package canteen;

import static org.junit.Assert.assertEquals;

import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.api.SignedMessages;
import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.base.SimulatorRuntime;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Random;
import javacard.framework.AID;
import org.junit.Before;
import org.junit.BeforeClass;

/** Phần dùng chung: một thẻ trắng trên jCardSim, gửi byte APDU như phần mềm sẽ gửi. */
public abstract class AppletTestBase {

    static final byte[] ID = Codec.unhex("00 00 00 00 00 00 03 E9");
    static final AID APPLET = new AID(Commands.APPLET_AID, (short) 0, (byte) 9);
    static final ProfileRecord AN = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.of(2028, 9, 30));
    static KeyPair school;

    SimulatorRuntime runtime;
    Simulator chip;
    byte[] data;

    @BeforeClass
    public static void createSchoolKey() throws Exception {
        school = newKeys(1024);
    }

    static KeyPair newKeys(int bits) throws Exception {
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

    int send(byte[] apdu) {
        byte[] r = chip.transmitCommand(apdu);
        data = Arrays.copyOf(r, r.length - 2);
        return (r[r.length - 2] & 0xFF) << 8 | r[r.length - 1] & 0xFF;
    }

    int send(Command c) {
        return send(c.toBytes());
    }

    void assertSw(int expected, Command c) {
        assertSw(expected, c.toBytes());
    }

    void assertSw(String why, int expected, Command c) {
        assertEquals(why, String.format("%04X", expected), String.format("%04X", send(c)));
    }

    void assertSw(int expected, byte[] apdu) {
        assertEquals(Codec.hex(apdu), String.format("%04X", expected), String.format("%04X", send(apdu)));
    }

    CardStatus status() {
        assertSw(0x9000, Commands.getStatus());
        return CardStatus.parse(data);
    }

    static Command init() {
        return Commands.issueInit(ID, "123456".toCharArray(), "87654321".toCharArray());
    }

    static Command schoolKey() {
        return Commands.setSchoolKey((RSAPublicKey) school.getPublic());
    }

    static byte[] sign(PrivateKey key, byte[] message) throws Exception {
        Signature s = Signature.getInstance("SHA1withRSA");
        s.initSign(key);
        s.update(message);
        return s.sign();
    }

    static Command terminate(byte[] id, int counter) throws Exception {
        return Commands.terminate(sign(school.getPrivate(), SignedMessages.terminate(id, counter)));
    }

    void issue() {
        assertSw(0x9000, init());
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, Commands.writeProfile(AN));
        assertSw(0x9000, Commands.issueFinish());
    }

    static Command verify(String pin) {
        return Commands.verifyPin(pin.toCharArray());
    }

    /** Dãy byte giả làm ảnh; cùng độ dài thì cùng nội dung. */
    static byte[] photo(int length) {
        byte[] p = new byte[length];
        new Random(length).nextBytes(p);
        return p;
    }

    static Command block(byte[] photo, int block) {
        int from = block * 240;
        int size = Math.min(240, photo.length - from);
        return Commands.writePhotoBlock(block, Arrays.copyOfRange(photo, from, from + (size + 15) / 16 * 16));
    }

    void writePhoto(byte[] photo) {
        for (int b = 0; b * 240 < photo.length; b++) {
            assertSw(0x9000, block(photo, b));
        }
        assertSw(0x9000, Commands.commitPhoto(photo.length));
    }

    byte[] readPhoto(int length) {
        byte[] all = new byte[0];
        for (int b = 0; b * 240 < length; b++) {
            assertSw(0x9000, Commands.readPhotoBlock(b));
            all = Codec.concat(all, data);
        }
        return all;
    }

    /** Rút thẻ ra rồi cắm lại. */
    void powerCycle() {
        chip.reset();
        assertSw(0x9000, Commands.select());
    }

    /** Đọc thẳng một biến bên trong applet để kiểm những thứ thẻ không bao giờ trả ra. */
    @SuppressWarnings("unchecked")
    <T> T inside(String field) throws Exception {
        Method getApplet = SimulatorRuntime.class.getDeclaredMethod("getApplet", AID.class);
        getApplet.setAccessible(true);
        Field f = CanteenApplet.class.getDeclaredField(field);
        f.setAccessible(true);
        return (T) f.get(getApplet.invoke(runtime, APPLET));
    }
}
