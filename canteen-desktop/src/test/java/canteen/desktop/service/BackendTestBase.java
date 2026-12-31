package canteen.desktop.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import canteen.api.CardOpException;
import canteen.api.ProfileRecord;
import canteen.desktop.data.AppConfig;
import canteen.desktop.data.CardRow;
import canteen.desktop.service.CardDesk.Found;
import canteen.desktop.service.IssuanceService.IssuedCard;
import canteen.desktop.service.Verdict.Kind;
import canteen.host.CardHost;
import canteen.link.PinService;
import canteen.link.SimCardService;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

/**
 * Ba thẻ trắng A, B, C trên card-host, một CSDL mới, quản trị viên đã đăng nhập.
 * Mặc định dùng H2. Muốn thử trên MySQL thì đặt biến môi trường CANTEEN_TEST_DB, ví dụ
 * {@code jdbc:mysql://localhost:3306/thu_%d?createDatabaseIfNotExist=true} và CANTEEN_TEST_USER, CANTEEN_TEST_PASSWORD.
 */
public abstract class BackendTestBase {

    static final ProfileRecord AN = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.now().plusYears(2));
    static final ProfileRecord BINH = new ProfileRecord("CT070118", "Trần Thị Bình",
            LocalDate.of(2004, 3, 8), "CT7A", "CNTT", "0355998877",
            ProfileRecord.Type.STUDENT, LocalDate.now().plusYears(2));
    static final String MYSQL = System.getenv("CANTEEN_TEST_DB");
    static final AtomicInteger DATABASES = new AtomicInteger((int) (System.nanoTime() & 0xFFFFFF) * 100);

    @Rule public TemporaryFolder files = new TemporaryFolder();
    AppConfig config;
    Backend backend;
    CardHost host;
    SimCardService tray;
    CardDesk desk;

    @Before
    public void open() throws Exception {
        config = newConfig(folder());
        backend = Backend.open(config);
        backend.access().createFirstAdmin("quantri", "Mat-khau-1");
        host = new CardHost(0);
        for (String name : List.of("A", "B", "C")) {
            host.create(name);
        }
        tray = new SimCardService(host.port());
        desk = new CardDesk();
        desk.setGate(backend.auth());
        desk.use(tray);
    }

    @After
    public void close() throws Exception {
        desk.close();
        host.close();
        backend.close();
    }

    /** Tên có dấu và dấu cách như trên máy thật; hệ thống không hỗ trợ tên có dấu thì dùng tên thường. */
    Path folder() {
        try {
            return files.getRoot().toPath().resolve("dữ liệu");
        } catch (InvalidPathException e) {
            return files.getRoot().toPath().resolve("du lieu");
        }
    }

    static AppConfig newConfig(Path folder) {
        AppConfig c = AppConfig.load(folder);
        return MYSQL == null ? c : new AppConfig(folder, String.format(MYSQL, DATABASES.incrementAndGet()),
                System.getenv("CANTEEN_TEST_USER"), System.getenv("CANTEEN_TEST_PASSWORD"), c.keystorePassword());
    }

    Found insert(String card) throws CardOpException {
        desk.endSession();
        tray.eject();
        tray.insert(card);
        return desk.connect();
    }

    IssuedCard issue(String card, ProfileRecord holder) throws CardOpException {
        assertEquals(Kind.BLANK, insert(card).verdict().kind());
        return desk.run(s -> backend.issuance().issue(s, holder, new byte[0], "123456".toCharArray()));
    }

    CardRow row(IssuedCard card) {
        return backend.cards().find(Long.parseLong(card.cardId())).orElseThrow();
    }

    void enterPin() throws CardOpException {
        desk.run(s -> {
            new PinService(s).verify("123456".toCharArray());
            return null;
        });
    }

    void assertBlocked(Kind why) {
        CardOpException e = assertThrows(CardOpException.class, this::enterPin);
        assertEquals(CardOpException.Kind.NOT_TRUSTED, e.kind());
        assertFalse(why.usable());
    }
}
