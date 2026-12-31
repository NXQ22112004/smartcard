package canteen.host;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardState;
import canteen.api.Codec;
import canteen.api.ProfileRecord;
import canteen.link.ApduLog;
import canteen.link.CardAuthenticator;
import canteen.link.CardIssuer;
import canteen.link.CardSession;
import canteen.link.CardWatcher;
import canteen.link.PinService;
import canteen.link.ProfileService;
import canteen.link.SimCardService;
import java.io.DataOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/** Đi trọn đường thật: phần mềm → TCP → card-host → jCardSim → applet. */
public class CardHostTest {

    private static KeyPair school;
    private CardHost host;

    @BeforeClass
    public static void keys() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(1024);
        school = g.generateKeyPair();
    }

    @Before
    public void start() throws Exception {
        host = new CardHost(0);
    }

    @After
    public void stop() throws Exception {
        host.close();
    }

    private SimCardService reader() throws CardOpException {
        return new SimCardService(host.port());
    }

    private static RSAPublicKey issue(CardSession s, int id) throws CardOpException {
        return new CardIssuer(s).issue(id(id), "123456".toCharArray(),
                "87654321".toCharArray(), (RSAPublicKey) school.getPublic(), holder(id), new byte[id],
                key -> { });
    }

    private static byte[] id(int id) {
        return Codec.unhex(String.format("%016X", id));
    }

    private static ProfileRecord holder(int id) {
        return new ProfileRecord("SV" + id, "Sinh viên " + id, LocalDate.of(2004, 11, 22), "CT7B", "CNTT",
                "0912345678", ProfileRecord.Type.STUDENT, LocalDate.of(2028, 9, 30));
    }

    @Test
    public void tatPhanMemTheVanCon() throws Exception {
        try (SimCardService r = reader()) {
            r.createCard("sv-1");
            r.insert("sv-1");
            try (CardSession s = CardSession.open(r, new ApduLog())) {
                issue(s, 1001);
            }
        }
        try (SimCardService r = reader()) {
            r.insert("sv-1");
            try (CardSession s = CardSession.open(r, new ApduLog())) {
                assertEquals(CardState.ACTIVE, s.status().state());
                assertEquals("00000000000003E9", s.status().cardId());
            }
        }
    }

    /** Từng có lỗi: các thẻ ảo dùng chung một chip nên tạo thẻ mới là xóa thẻ cũ. */
    @Test
    public void moiTheMotChipRieng() throws Exception {
        try (SimCardService r = reader()) {
            r.createCard("sv-1");
            r.insert("sv-1");
            RSAPublicKey first;
            try (CardSession s = CardSession.open(r, new ApduLog())) {
                first = issue(s, 1);
                assertTrue("kiểm được ngay sau khi phát hành", CardAuthenticator.holdsKey(s, id(1), first));
                assertFalse("đúng khóa mà sai mã thẻ", CardAuthenticator.holdsKey(s, id(2), first));
            }
            r.eject();
            r.createCard("sv-2");
            r.insert("sv-2");
            try (CardSession s = CardSession.open(r, new ApduLog())) {
                assertEquals("thẻ mới phải trắng", CardState.BLANK, s.status().state());
                assertNotEquals(first, issue(s, 2));
                assertFalse("chip khác, khóa khác", CardAuthenticator.holdsKey(s, id(2), first));
            }
            r.eject();
            r.insert("sv-1");
            try (CardSession s = CardSession.open(r, new ApduLog())) {
                assertEquals("0000000000000001", s.status().cardId());
                assertEquals(first, new CardIssuer(s).readPublicKey());
            }
        }
    }

    /** Hỏi lại số cũ thì kẻ gian chỉ cần phát lại câu trả lời đã ghi được. */
    @Test
    public void moiLanKiemTheHoiMotSoKhac() throws Exception {
        List<String> asked = new ArrayList<>();
        ApduLog log = new ApduLog();
        log.addListener(line -> {
            if (line.contains("INTERNAL_AUTH")) {
                asked.add(line);
            }
        });
        try (SimCardService r = reader()) {
            r.createCard("sv-1");
            r.insert("sv-1");
            try (CardSession s = CardSession.open(r, log)) {
                RSAPublicKey key = issue(s, 1);
                assertTrue(CardAuthenticator.holdsKey(s, id(1), key));
                assertTrue(CardAuthenticator.holdsKey(s, id(1), key));
            }
        }
        assertEquals(2, asked.size());
        assertNotEquals(asked.get(0), asked.get(1));
    }

    @Test
    public void motTheChiOMotDauDoc() throws Exception {
        try (SimCardService a = reader(); SimCardService b = reader()) {
            a.createCard("sv-1");
            a.createCard("sv-2");
            a.insert("sv-1");
            assertTrue(a.isCardPresent());
            assertFalse(b.isCardPresent());
            assertThrows(CardOpException.class, () -> b.insert("sv-1"));
            assertThrows("đầu đọc đang có thẻ", CardOpException.class, () -> a.insert("sv-2"));
            assertEquals(List.of(new SimCardService.TrayCard("sv-1", true),
                    new SimCardService.TrayCard("sv-2", false)), b.cards());
            a.eject();
            b.insert("sv-1");
            assertTrue(b.isCardPresent());
        }
    }

    @Test
    public void matKetNoiThiTheTuVeKhay() throws Exception {
        try (SimCardService b = reader()) {
            SimCardService a = reader();
            a.createCard("sv-1");
            a.insert("sv-1");
            a.close();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (b.cards().get(0).inUse() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            b.insert("sv-1");
        }
    }

    @Test
    public void chuaCamTheThiBaoLoiRoRang() throws Exception {
        try (SimCardService r = reader()) {
            CardOpException e = assertThrows(CardOpException.class, () -> CardSession.open(r, new ApduLog()));
            assertEquals(Kind.DISCONNECTED, e.kind());
            assertTrue(e.getMessage().contains("Chưa cắm thẻ"));
            assertThrows(CardOpException.class, () -> r.insert("khong-co"));
            assertThrows(CardOpException.class, () -> r.createCard("tên có dấu"));
            r.createCard("sv-1");
            assertThrows("trùng tên", CardOpException.class, () -> r.createCard("sv-1"));
        }
    }

    @Test
    public void khongCoCardHost() throws Exception {
        int port = host.port();
        host.close();
        assertEquals(Kind.DISCONNECTED, assertThrows(CardOpException.class, () -> new SimCardService(port)).kind());
    }

    @Test
    public void cardHostTatGiuaChung() throws Exception {
        try (SimCardService r = reader()) {
            r.createCard("sv-1");
            r.insert("sv-1");
            CardSession s = CardSession.open(r, new ApduLog());
            host.close();
            assertEquals(Kind.DISCONNECTED, assertThrows(CardOpException.class, s::status).kind());
            s.close();
        }
    }

    /** Tám quầy phát hành tám thẻ cùng lúc, không thẻ nào lẫn sang thẻ khác. */
    @Test
    public void nhieuDauDocCungLuc() throws Exception {
        int n = 8;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<RSAPublicKey>> jobs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int id = i + 1;
            Callable<RSAPublicKey> job = () -> {
                try (SimCardService r = reader()) {
                    r.createCard("sv-" + id);
                    r.insert("sv-" + id);
                    try (CardSession s = CardSession.open(r, new ApduLog())) {
                        RSAPublicKey key = issue(s, id);
                        for (int k = 0; k < 20; k++) {
                            assertEquals(String.format("%016X", id), s.status().cardId());
                        }
                        new PinService(s).verify("123456".toCharArray());
                        ProfileService.CardHolder read = new ProfileService(s).read();
                        assertEquals(holder(id), read.profile());
                        assertEquals(id, read.photo().length);
                        return key;
                    }
                }
            };
            jobs.add(pool.submit(job));
        }
        RSAPublicKey previous = null;
        for (Future<RSAPublicKey> job : jobs) {
            RSAPublicKey key = job.get(60, TimeUnit.SECONDS);
            assertNotEquals(previous, key);
            previous = key;
        }
        pool.shutdown();
    }

    /** Client gửi rác hoặc bỏ dở không được làm sập card-host. */
    @Test
    public void khungTinHongKhongLamSapMayChu() throws Exception {
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), host.port())) {
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeByte('A');
            out.writeShort(5000);
            out.write(new byte[10]);
        }
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), host.port())) {
            s.getOutputStream().write(new byte[] {0x7F, 0, 0});
            assertEquals("thao tác lạ: báo lỗi", 1, s.getInputStream().read());
        }
        try (SimCardService r = reader()) {
            r.createCard("sv-1");
            r.insert("sv-1");
            r.connect();
            assertTrue("APDU quá ngắn không làm chết đầu đọc", tryTransmit(r, new byte[0]));
            assertTrue(tryTransmit(r, new byte[] {(byte) 0x80}));
            assertTrue(tryTransmit(r, new byte[5000]));
            assertTrue(r.isCardPresent());
        }
    }

    private static boolean tryTransmit(SimCardService r, byte[] apdu) {
        try {
            r.transmit(apdu);
        } catch (CardOpException e) {
            return e.getMessage() != null;
        }
        return true;
    }

    @Test
    public void baoKhiCamVaRutThe() throws Exception {
        BlockingQueue<Boolean> events = new LinkedBlockingQueue<>();
        try (SimCardService r = reader()) {
            CardWatcher watcher = new CardWatcher(r, events::add);
            r.createCard("sv-1");
            r.insert("sv-1");
            assertEquals(Boolean.TRUE, events.poll(3, TimeUnit.SECONDS));
            r.eject();
            assertEquals(Boolean.FALSE, events.poll(3, TimeUnit.SECONDS));
            watcher.close();
        }
    }
}
