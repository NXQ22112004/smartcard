package canteen.link;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import canteen.CanteenApplet;
import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardState;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.smartcardio.CardTerminalSimulator;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javacard.framework.AID;
import javax.smartcardio.CardTerminal;
import org.junit.Before;
import org.junit.Test;

/** Đi qua đúng thư viện javax.smartcardio mà JCIDE và thẻ thật sẽ dùng. */
public class PcscCardServiceTest {

    private static final ProfileRecord AN = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0355998877",   // không chứa dãy số của PIN/PUK
            ProfileRecord.Type.STUDENT, LocalDate.of(2028, 9, 30));

    private CardTerminal terminal;
    private PcscCardService service;
    private final List<String> lines = new ArrayList<>();
    private final ApduLog log = new ApduLog();

    @Before
    public void insertCard() {
        CardSimulator card = new CardSimulator();
        byte[] parameters = Commands.installParameters();
        card.installApplet(new AID(Commands.APPLET_AID, (short) 0, (byte) 9), CanteenApplet.class,
                parameters, (short) 0, (byte) parameters.length);
        terminal = CardTerminalSimulator.terminal(card);
        service = new PcscCardService(terminal);
        log.addListener(lines::add);
    }

    private static KeyPair keys() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(1024);
        return g.generateKeyPair();
    }

    @Test
    public void phatHanhRoiVoHieu() throws Exception {
        KeyPair school = keys();
        try (CardSession s = CardSession.open(service, log)) {
            CardIssuer issuer = new CardIssuer(s);
            RSAPublicKey key = issue(s, school, new byte[0]);
            assertEquals(key, issuer.readPublicKey());
            assertEquals(CardState.ACTIVE, s.status().state());
            CardOpException again = assertThrows(CardOpException.class, () -> issue(s, school, new byte[0]));
            assertEquals(Kind.WRONG_STATE, again.kind());
            assertEquals(Kind.BAD_SIGNATURE,
                    assertThrows(CardOpException.class, () -> issuer.terminate(SchoolSigner.with(keys().getPrivate()))).kind());
            issuer.terminate(SchoolSigner.with(school.getPrivate()));
            assertEquals(CardState.TERMINATED, s.status().state());
        }
        String all = String.join("\n", lines);
        assertFalse("nhật ký không lộ PIN", all.contains("31 32 33 34 35 36"));
        assertFalse("nhật ký không lộ PUK", all.contains("38 37 36 35"));
        assertTrue(all.contains("ISSUE_INIT"));
    }

    private static RSAPublicKey issue(CardSession s, KeyPair school, byte[] photo) throws CardOpException {
        return new CardIssuer(s).issue(new byte[8], "123456".toCharArray(), "87654321".toCharArray(),
                (RSAPublicKey) school.getPublic(), AN, photo, key -> { });
    }

    @Test
    public void lenhCoPinBiXoaSauKhiGui() throws Exception {
        try (CardSession s = CardSession.open(service, log)) {
            Command verify = Commands.verifyPin("123456".toCharArray());
            CardOpException e = assertThrows("thẻ trắng chưa có PIN", CardOpException.class, () -> s.send(verify));
            assertEquals(Kind.WRONG_STATE, e.kind());
            assertEquals(0, verify.toBytes()[5]);
        }
    }

    @Test
    public void troDoiPinPukVaHoSo() throws Exception {
        byte[] photo = new byte[7201];
        new java.util.Random(1).nextBytes(photo);
        try (CardSession s = CardSession.open(service, log)) {
            PinService pins = new PinService(s);
            ProfileService profiles = new ProfileService(s);
            issue(s, keys(), photo);
            assertEquals(Kind.PIN_REQUIRED, assertThrows(CardOpException.class, profiles::read).kind());

            char[] typed = "123456".toCharArray();
            pins.verify(typed);
            assertEquals("PIN bị xóa khỏi bộ nhớ sau khi gửi", "000000", new String(typed));
            assertEquals(AN, profiles.read().profile());
            assertArrayEquals(photo, profiles.read().photo());

            assertThrows("PIN mới trùng PIN cũ", IllegalArgumentException.class,
                    () -> pins.change("123456".toCharArray(), "123456".toCharArray()));
            pins.change("123456".toCharArray(), "111222".toCharArray());
            for (int left = 2; left >= 0; left--) {
                assertEquals(left, assertThrows(CardOpException.class,
                        () -> pins.verify("123456".toCharArray())).triesLeft());
            }
            assertEquals(Kind.BLOCKED, assertThrows(CardOpException.class,
                    () -> pins.verify("111222".toCharArray())).kind());
            pins.unblock("87654321".toCharArray(), "333444".toCharArray());
            pins.verify("333444".toCharArray());
            pins.logout();
            assertEquals(Kind.PIN_REQUIRED, assertThrows(CardOpException.class, profiles::read).kind());
        }
        String all = String.join("\n", lines);
        for (String secret : List.of("31 32 33 34 35 36", "31 31 31 32 32 32", "38 37 36 35", "33 33 33 34 34 34")) {
            assertFalse("nhật ký không lộ PIN/PUK", all.contains(secret));
        }
    }

    @Test
    public void duLieuSaiThiKhongDongVaoThe() throws Exception {
        try (CardSession s = CardSession.open(service, log)) {
            assertThrows(IllegalArgumentException.class, () -> issue(s, keys(), new byte[8193]));
            assertEquals(0, s.status().steps());
        }
    }

    @Test
    public void theKhongCoApplet() {
        CardSimulator other = new CardSimulator();
        CardOpException e = assertThrows(CardOpException.class,
                () -> CardSession.open(new PcscCardService(CardTerminalSimulator.terminal(other)), log));
        assertEquals(Kind.INCOMPATIBLE, e.kind());
    }

    @Test
    public void chonDauDoc() throws Exception {
        CardTerminal contactless = named("JAVACOS Virtual Contactless Reader 1");
        CardTerminal contact = named("JAVACOS Virtual Contact Reader 0");
        assertEquals(contact, PcscCardService.choose(List.of(contactless, contact), ""));
        assertEquals(contactless, PcscCardService.choose(List.of(contactless, contact), contactless.getName()));
        assertEquals(contactless, PcscCardService.choose(List.of(contactless), null));
        assertThrows(CardOpException.class, () -> PcscCardService.choose(List.of(contact), "ACR39U"));
    }

    @Test
    public void nhieuLuongKhongChenNhau() throws Exception {
        try (CardSession s = CardSession.open(service, log)) {
            CountDownLatch inside = new CountDownLatch(1);
            CountDownLatch otherDone = new CountDownLatch(1);
            Thread other = new Thread(() -> {
                try {
                    inside.await();
                    s.status();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                otherDone.countDown();
            });
            other.start();
            s.exclusive(() -> {
                inside.countDown();
                s.status();
                assertFalse("luồng khác phải đợi", await(otherDone, 200));
                return s.status();
            });
            assertTrue(await(otherDone, 2000));
        }
    }

    private static boolean await(CountDownLatch latch, long ms) {
        try {
            return latch.await(ms, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private static CardTerminal named(String name) {
        return new CardTerminal() {
            @Override public String getName() { return name; }
            @Override public javax.smartcardio.Card connect(String p) { throw new UnsupportedOperationException(); }
            @Override public boolean isCardPresent() { return true; }
            @Override public boolean waitForCardPresent(long t) { return true; }
            @Override public boolean waitForCardAbsent(long t) { return false; }
        };
    }
}
