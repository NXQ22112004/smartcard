package canteen.desktop.service;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import canteen.api.CardOpException;
import canteen.api.CardState;
import canteen.api.ProfileRecord;
import canteen.desktop.data.AppConfig;
import canteen.desktop.data.AuditRepo.Action;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.CardRow.Status;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo;
import canteen.desktop.data.Student;
import canteen.desktop.data.StudentRepo;
import canteen.desktop.service.CardDesk.Found;
import canteen.desktop.service.IssuanceService.IssuedCard;
import canteen.desktop.service.Verdict.Kind;
import canteen.host.CardHost;
import canteen.link.CardIssuer;
import canteen.link.PinService;
import canteen.link.SimCardService;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * CSDL, kho khóa, kiểm thẻ thật giả, sửa hồ sơ: chạy với thẻ ảo thật và CSDL thật, không cần màn hình.
 * Mặc định dùng H2. Muốn thử trên MySQL thì đặt biến môi trường CANTEEN_TEST_DB, ví dụ
 * {@code jdbc:mysql://localhost:3306/thu_%d?createDatabaseIfNotExist=true} và CANTEEN_TEST_USER, CANTEEN_TEST_PASSWORD.
 */
public class BackendTest {

    private static final ProfileRecord AN = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.now().plusYears(2));
    private static final String MYSQL = System.getenv("CANTEEN_TEST_DB");
    private static final AtomicInteger DATABASES = new AtomicInteger((int) (System.nanoTime() & 0xFFFFFF) * 100);

    @Rule public TemporaryFolder files = new TemporaryFolder();
    private AppConfig config;
    private Backend backend;
    private CardHost host;
    private SimCardService tray;
    private CardDesk desk;

    @Before
    public void open() throws Exception {
        config = newConfig(folder());
        backend = Backend.open(config);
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
    private Path folder() {
        try {
            return files.getRoot().toPath().resolve("dữ liệu");
        } catch (InvalidPathException e) {
            return files.getRoot().toPath().resolve("du lieu");
        }
    }

    private static AppConfig newConfig(Path folder) {
        AppConfig c = AppConfig.load(folder);
        return MYSQL == null ? c : new AppConfig(folder, String.format(MYSQL, DATABASES.incrementAndGet()),
                System.getenv("CANTEEN_TEST_USER"), System.getenv("CANTEEN_TEST_PASSWORD"), c.keystorePassword());
    }

    private Found insert(String card) throws CardOpException {
        desk.endSession();
        tray.eject();
        tray.insert(card);
        return desk.connect();
    }

    private IssuedCard issue(String card, ProfileRecord holder) throws CardOpException {
        assertEquals(Kind.BLANK, insert(card).verdict().kind());
        return desk.run(s -> backend.issuance().issue(s, holder, new byte[0], "123456".toCharArray()));
    }

    private CardRow row(IssuedCard card) {
        return backend.cards().find(Long.parseLong(card.cardId())).orElseThrow();
    }

    private void enterPin() throws CardOpException {
        desk.run(s -> {
            new PinService(s).verify("123456".toCharArray());
            return null;
        });
    }

    private void assertBlocked(Kind why) {
        CardOpException e = assertThrows(CardOpException.class, this::enterPin);
        assertEquals(CardOpException.Kind.NOT_TRUSTED, e.kind());
        assertFalse(why.usable());
    }

    // ---- Cấu hình và kho khóa ----

    @Test
    public void moLaiVanLaKhoaCu() {
        AppConfig again = AppConfig.load(config.folder());
        assertEquals(config.keystorePassword(), again.keystorePassword());
        assertEquals(24, again.keystorePassword().length());
        assertEquals(SchoolKeys.open(config.folder(), config.keystorePassword()).publicKey(),
                SchoolKeys.open(again.folder(), again.keystorePassword()).publicKey());
        assertFalse(Files.exists(config.folder().resolve(SchoolKeys.FILE + ".moi")));
    }

    @Test
    public void saiMatKhauKhoThiBaoLoiKhongGhiDe() throws Exception {
        Path file = config.folder().resolve(SchoolKeys.FILE);
        byte[] before = Files.readAllBytes(file);
        assertTrue(assertThrows(DataException.class, () -> SchoolKeys.open(config.folder(), "sai-mat-khau"))
                .getMessage().contains("keystore.password"));
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test
    public void pukCatKinVaGanVoiMaThe() {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        byte[] sealed = keys.sealPuk(1001, "87654321".toCharArray());
        assertFalse(new String(sealed, StandardCharsets.ISO_8859_1).contains("87654321"));
        assertEquals("87654321", new String(keys.openPuk(1001, sealed)));
        assertThrows("chép sang dòng của thẻ khác", DataException.class, () -> keys.openPuk(1002, sealed));
        sealed[14] ^= 1;
        assertThrows("bị sửa một bit", DataException.class, () -> keys.openPuk(1001, sealed));
        assertThrows(DataException.class, () -> keys.openPuk(1001, new byte[3]));
    }

    // ---- CSDL ----

    @Test
    public void luuVaDocLaiSinhVien() {
        StudentRepo students = backend.students();
        assertEquals("năm người mẫu", 5, students.all().size());
        assertEquals(Student.of(AN), students.find("CT070244").orElseThrow());
        Student tricky = new Student("X1", "O'Hara\\ '); DROP TABLE cards; --", LocalDate.of(2000, 2, 29), "Lớp Ưu",
                "ĐTVT", "0900000001", ProfileRecord.Type.STAFF);
        students.save(tricky);
        students.save(tricky);
        assertEquals("ký tự lạ không phá được câu lệnh", tricky, students.find("X1").orElseThrow());
        assertEquals(6, students.all().size());
        assertTrue(students.find("khong-co").isEmpty());
    }

    @Test
    public void loiGiuaChungThiKhongGhiGi() {
        try (Database db = new Database(newConfig(files.getRoot().toPath().resolve("giao-dich")))) {
            StudentRepo students = new StudentRepo(db);
            assertThrows(DataException.class, () -> db.transaction(() -> {
                students.save(new Student("Y1", "Một", LocalDate.of(2000, 1, 1), "L", "K", "0900000001",
                        ProfileRecord.Type.STUDENT));
                students.save(new Student("Y2", "Tên quá dài " + "a".repeat(60), LocalDate.of(2000, 1, 1), "L", "K",
                        "0900000001", ProfileRecord.Type.STUDENT));
            }));
            assertTrue("dòng thứ nhất cũng phải mất", students.find("Y1").isEmpty());
        }
    }

    @Test
    public void matKhauNhanVienChiLuuBanBam() {
        try (Database db = new Database(newConfig(files.getRoot().toPath().resolve("nhan-vien")))) {
            StaffRepo staff = new StaffRepo(db);
            staff.add("thungan", "Mat-khau-1", StaffRepo.Role.CASHIER);
            assertEquals(StaffRepo.Role.CASHIER, staff.login("thungan", "Mat-khau-1").orElseThrow().role());
            assertTrue(staff.login("thungan", "mat-khau-1").isEmpty());
            assertTrue(staff.login("khong-co", "Mat-khau-1").isEmpty());
            String stored = db.query("SELECT password_hash FROM staff", r -> r.getString(1)).get(0);
            assertTrue(stored, stored.startsWith("$2a$") && stored.length() == 60);
            assertThrows("trùng tên", DataException.class, () -> staff.add("thungan", "x", StaffRepo.Role.ADMIN));
        }
    }

    // ---- Phát hành ----

    @Test
    public void phatHanhXongThiSoSachDayDu() throws Exception {
        IssuedCard card = issue("A", AN);
        assertEquals("phát hành xong là kiểm được ngay", Kind.GENUINE, desk.refresh().verdict().kind());
        CardRow row = row(card);
        assertEquals(Status.ACTIVE, row.status());
        assertEquals("Nguyễn Văn An", row.fullName());
        assertEquals(LocalDate.now(), row.issuedAt().toLocalDate());
        assertEquals(AN.expiry(), row.expiry());
        assertEquals(card.puk(), new String(backend.readPuk(row.cardId())));
        assertEquals(List.of(Action.READ_PUK, Action.ISSUE),
                backend.audit().latest(5).stream().map(e -> e.action()).toList());
        assertEquals(List.of(row), backend.cards().search("nguyễn văn"));
        assertEquals(List.of(row), backend.cards().search("ct0702"));
        assertEquals(List.of(row), backend.cards().search(card.cardId().substring(3)));
        assertTrue("dấu % là chữ thường, không phải ký tự đại diện", backend.cards().search("%").isEmpty());
    }

    @Test
    public void capTheMoiThiTheCuHetDung() throws Exception {
        IssuedCard old = issue("A", AN);
        issue("B", AN);
        assertEquals(Status.REPLACED, row(old).status());
        assertEquals(Kind.REPLACED, insert("A").verdict().kind());
        assertBlocked(Kind.REPLACED);
        assertEquals(Kind.GENUINE, insert("B").verdict().kind());
    }

    @Test
    public void phatHanhHongThiKhongDeLaiRac() throws Exception {
        issue("A", AN);
        assertThrows("thẻ này không còn trắng", CardOpException.class, () -> desk.run(s ->
                backend.issuance().issue(s, AN, new byte[0], "123456".toCharArray())));
        assertEquals(1, backend.cards().search("").size());
        assertEquals("thẻ cũ không bị ảnh hưởng", Status.ACTIVE, backend.cards().search("").get(0).status());
    }

    /** Thẻ đã ghi xong nhưng phần mềm tắt trước khi kịp ghi sổ: lần cắm sau tự hoàn tất. */
    @Test
    public void tatMayNgaySauKhiThePhatHanh() throws Exception {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        insert("A");
        backend.cards().start(77, AN.studentId(), keys.sealPuk(77, "87654321".toCharArray()), AN.expiry());
        desk.run(s -> new CardIssuer(s).issue(ByteBuffer.allocate(8).putLong(77).array(), "123456".toCharArray(),
                "87654321".toCharArray(), keys.publicKey(), AN, new byte[0], k -> backend.cards().saveKey(77, k)));
        assertEquals(Status.PENDING, backend.cards().find(77).orElseThrow().status());
        assertEquals(Kind.GENUINE, insert("A").verdict().kind());
        assertEquals(Status.ACTIVE, backend.cards().find(77).orElseThrow().status());
        enterPin();
    }

    /** CSDL không lưu được khóa công khai thì thẻ phải còn trắng. */
    @Test
    public void khongLuuDuocKhoaThiTheVanTrang() throws Exception {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        insert("A");
        assertThrows(DataException.class, () -> desk.run(s -> new CardIssuer(s).issue(new byte[8],
                "123456".toCharArray(), "87654321".toCharArray(), keys.publicKey(), AN, new byte[0], k -> {
                    throw new DataException("đầy ổ đĩa");
                })));
        assertEquals(CardState.BLANK, desk.refresh().status().state());
    }

    // ---- Thẻ thật, thẻ giả ----

    @Test
    public void theGiaChepMaThe() throws Exception {
        IssuedCard real = issue("A", AN);
        String id = desk.refresh().status().cardId();
        insert("B");
        desk.run(s -> {
            ForgeryDemo.write(s, id);
            return null;
        });
        Found fake = desk.refresh();
        assertEquals("nhìn mã thì y hệt", id, fake.status().cardId());
        assertEquals(Kind.FORGED, fake.verdict().kind());
        assertBlocked(Kind.FORGED);
        assertEquals(Kind.FORGED, insert("B").verdict().kind());
        assertEquals(Action.FORGED_CARD, backend.audit().latest(1).get(0).action());
        assertEquals("thẻ thật vẫn dùng được", Status.ACTIVE, row(real).status());
        assertEquals(Kind.GENUINE, insert("A").verdict().kind());
    }

    /** Kiểm thẻ thật xong rồi tráo thẻ giả vào: phiên mới phải kiểm lại từ đầu. */
    @Test
    public void traoTheGiuaChung() throws Exception {
        issue("A", AN);
        String id = desk.refresh().status().cardId();
        insert("B");
        desk.run(s -> {
            ForgeryDemo.write(s, id);
            return null;
        });
        assertEquals(Kind.GENUINE, insert("A").verdict().kind());
        enterPin();
        tray.eject();
        assertThrows("thẻ thật vừa bị rút", CardOpException.class, this::enterPin);
        tray.insert("B");
        assertBlocked(Kind.FORGED);
    }

    @Test
    public void theLaKhongDoTruongCap() throws Exception {
        SchoolKeys keys = SchoolKeys.open(config.folder(), config.keystorePassword());
        insert("A");
        desk.run(s -> new CardIssuer(s).issue(new byte[] {0, 0, 0, 0, 0, 0, 0, 9}, "123456".toCharArray(),
                "87654321".toCharArray(), keys.publicKey(), AN, new byte[0], k -> { }));
        assertEquals(Kind.UNKNOWN, desk.refresh().verdict().kind());
        assertBlocked(Kind.UNKNOWN);
    }

    @Test
    public void chuaMoCsdlThiKhongLamGiVoiThe() throws Exception {
        issue("A", AN);
        desk.close();
        desk = new CardDesk();   // chưa gọi setGate
        tray = new SimCardService(host.port());
        tray.insert("A");
        desk.use(tray);
        assertEquals(Kind.UNCHECKED, desk.connect().verdict().kind());
        assertBlocked(Kind.UNCHECKED);
    }

    @Test
    public void baoMatRoiTimThay() throws Exception {
        IssuedCard card = issue("A", AN);
        long id = Long.parseLong(card.cardId());
        backend.setLost(id, true);
        assertEquals(Kind.LOST, insert("A").verdict().kind());
        assertBlocked(Kind.LOST);
        assertThrows("báo mất hai lần", DataException.class, () -> backend.setLost(id, true));
        backend.setLost(id, false);
        assertEquals(Kind.GENUINE, insert("A").verdict().kind());
    }

    @Test
    public void theHetHanVanLaTheThat() throws Exception {
        issue("A", new ProfileRecord(AN.studentId(), AN.fullName(), AN.birthDate(), AN.className(), AN.faculty(),
                AN.phone(), AN.type(), LocalDate.now().minusDays(1)));
        assertEquals(Kind.EXPIRED, insert("A").verdict().kind());
        enterPin();
        assertEquals(Kind.EXPIRED, desk.refresh().verdict().kind());
        desk.run(s -> backend.holders().update(s, AN));
        assertEquals("gia hạn xong là dùng được ngay, không phải cắm lại", Kind.GENUINE, desk.refresh().verdict().kind());
    }

    @Test
    public void theKhoaPinVanKiemDuoc() throws Exception {
        issue("A", AN);
        for (int i = 0; i < 3; i++) {
            assertThrows(CardOpException.class, () -> desk.run(s -> {
                new PinService(s).verify("000000".toCharArray());
                return null;
            }));
        }
        Found found = insert("A");
        assertEquals(CardState.PIN_BLOCKED, found.status().state());
        assertEquals(Kind.GENUINE, found.verdict().kind());
    }

    // ---- Sửa hồ sơ ----

    @Test
    public void suaHoSoGhiCaTheLanCsdl() throws Exception {
        IssuedCard card = issue("A", AN);
        ProfileRecord moved = new ProfileRecord(AN.studentId(), AN.fullName(), AN.birthDate(), "AT19A", "ATTT",
                AN.phone(), AN.type(), LocalDate.now().plusYears(3));
        assertThrows("chưa có PIN", CardOpException.class, () -> desk.run(s -> backend.holders().update(s, moved)));
        assertEquals("CSDL chưa đổi gì", "CT7B", backend.students().find("CT070244").orElseThrow().className());
        enterPin();
        assertEquals(moved, desk.run(s -> backend.holders().update(s, moved)));
        assertEquals("AT19A", backend.students().find("CT070244").orElseThrow().className());
        assertEquals(moved.expiry(), row(card).expiry());
        assertEquals(1, row(card).lastCounter());

        assertEquals("0355998877", desk.run(s -> backend.holders().setPhone(s, "0355998877")).phone());
        assertEquals("0355998877", backend.students().find("CT070244").orElseThrow().phone());
        assertEquals("AT19A", desk.run(s -> backend.holders().read(s)).profile().className());
    }

    @Test
    public void docTheThiCsdlKhopLaiVoiThe() throws Exception {
        issue("A", AN);
        Student wrong = new Student(AN.studentId(), AN.fullName(), AN.birthDate(), "SAI", "SAI", "0900000000", AN.type());
        backend.students().save(wrong);
        enterPin();
        desk.run(s -> backend.holders().read(s));
        assertEquals(Student.of(AN), backend.students().find(AN.studentId()).orElseThrow());
        assertNull("không đụng tới dòng khác", backend.students().find("SAI").orElse(null));
    }
}
