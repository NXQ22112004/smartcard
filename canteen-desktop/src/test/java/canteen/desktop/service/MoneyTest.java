package canteen.desktop.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import canteen.api.CardOpException;
import canteen.api.Codec;
import canteen.api.ProfileRecord;
import canteen.api.SignedMessages;
import canteen.api.WalletState;
import canteen.desktop.data.AuditRepo.Action;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.DataException;
import canteen.desktop.data.Database;
import canteen.desktop.data.MenuRepo.MenuItem;
import canteen.desktop.data.OrderRepo.Line;
import canteen.desktop.data.ReportRepo.DayTotal;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.StaffRepo.Staff;
import canteen.desktop.data.TransactionRepo;
import canteen.desktop.data.TxRow;
import canteen.desktop.data.TxRow.Status;
import canteen.desktop.data.TxRow.Type;
import canteen.desktop.service.IssuanceService.IssuedCard;
import canteen.desktop.service.MoneyService.Done;
import canteen.desktop.service.ReportService.Report;
import canteen.desktop.service.Verdict.Kind;
import canteen.link.CardAuthenticator;
import canteen.link.CardService;
import canteen.link.SimCardService;
import canteen.link.WalletService;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Before;
import org.junit.Test;

/** Đợt 3: nạp tiền, bán hàng, đối soát, cấp lại thẻ, phân quyền, báo cáo. */
public class MoneyTest extends BackendTestBase {

    private static final LocalDate TODAY = LocalDate.now();
    private static final int PAY = 0x42;
    private static final int TOPUP = 0x41;

    private MenuItem rice;
    private MenuItem tea;

    @Before
    public void readMenu() {
        rice = dish("Cơm gà");
        tea = dish("Trà đá");
    }

    private MenuItem dish(String name) {
        return backend.menu().stream().filter(m -> m.name().equals(name)).findFirst().orElseThrow();
    }

    /** Một cơm gà 30 và hai trà đá 5: tổng 40. */
    private List<Line> lunch() {
        return List.of(line(rice, 1), line(tea, 2));
    }

    private static Line line(MenuItem item, int qty) {
        return new Line(item.id(), item.name(), item.price(), qty);
    }

    private Done topUp(int amount) throws CardOpException {
        enterPin();
        return desk.run(s -> backend.money().topUp(s, amount));
    }

    private Done buy(List<Line> cart) throws CardOpException {
        enterPin();
        return desk.run(s -> backend.money().pay(s, cart));
    }

    private Ledger.Opened openWallet() throws CardOpException {
        enterPin();
        return desk.run(s -> backend.money().open(s));
    }

    private TxRow tx(long id) {
        try (Database db = new Database(config)) {
            return new TransactionRepo(db).find(id).orElseThrow();
        }
    }

    // ---- Nạp và trả ----

    @Test
    public void napRoiMuaCom() throws Exception {
        IssuedCard card = issue("A", AN);
        Done in = topUp(200);
        assertEquals(200, in.receipt().balance());
        assertTrue(in.booked());

        Done out = buy(lunch());
        assertEquals(160, out.receipt().balance());
        TxRow booked = tx(out.transactionId());
        assertEquals(Status.CONFIRMED, booked.status());
        assertEquals(Integer.valueOf(160), booked.balance());
        assertEquals(Integer.valueOf(2), booked.counter());
        assertTrue("sổ giữ chữ ký của thẻ", booked.signed());
        assertEquals(160, row(card).lastBalance());
        assertEquals(2, row(card).lastCounter());

        var order = backend.orders().ofTransaction(out.transactionId());
        assertEquals(40, order.total());
        assertEquals("quantri", order.cashier());
        assertEquals(lunch(), order.lines());

        Ledger.Opened opened = openWallet();
        assertEquals(new WalletState(160, 40, 100, TODAY, 2), opened.wallet());
        assertEquals(2, opened.history().size());
        assertTrue(opened.alerts().toString(), opened.alerts().isEmpty());
        assertTrue(opened.settled().isEmpty());
    }

    /** Chữ ký cất trong sổ phải kiểm lại được bất cứ lúc nào: đó là bằng chứng chống chối cãi. */
    @Test
    public void bienNhanTrongSoKiemLaiDuoc() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(100);
        Done out = buy(lunch());
        byte[] id = IssuanceService.cardIdBytes(Long.parseLong(card.cardId()));
        try (Database db = new Database(config)) {
            byte[][] saved = db.query("SELECT nonce, signature FROM transactions WHERE id = ?",
                    r -> new byte[][] {r.getBytes(1), r.getBytes(2)}, out.transactionId()).get(0);
            int day = Codec.toDays(TODAY);
            assertTrue(CardAuthenticator.signed(row(card).publicKey(),
                    SignedMessages.receipt(false, id, 40, 60, 2, day, saved[0]), saved[1]));
            assertFalse("căn tin sửa sổ thành 50 là lộ", CardAuthenticator.signed(row(card).publicKey(),
                    SignedMessages.receipt(false, id, 50, 60, 2, day, saved[0]), saved[1]));
        }
    }

    @Test
    public void theTuChoiThiSoGhiThatBai() throws Exception {
        issue("A", AN);
        topUp(20);
        CardOpException poor = assertThrows(CardOpException.class, () -> buy(lunch()));
        assertEquals(CardOpException.Kind.INSUFFICIENT_FUNDS, poor.kind());
        assertTrue("thẻ nói rõ là từ chối thì không có gì phải dò lại", openWallet().settled().isEmpty());
        topUp(500);
        CardOpException limit = assertThrows(CardOpException.class, () -> buy(List.of(line(rice, 4))));
        assertEquals(CardOpException.Kind.LIMIT_EXCEEDED, limit.kind());
        assertEquals(480 + 40 - 40, buy(lunch()).receipt().balance());
        Ledger.Opened opened = openWallet();
        assertTrue("giao dịch bị từ chối không làm lệch sổ", opened.alerts().isEmpty() && opened.settled().isEmpty());
        assertEquals(40, backend.reports().report(TODAY, TODAY).summary().revenue());
    }

    @Test
    public void soTienVaGioHangKhongHopLe() throws Exception {
        issue("A", AN);
        for (int bad : new int[] {0, -5, 5001}) {
            assertThrows(IllegalArgumentException.class, () -> topUp(bad));
        }
        assertThrows(IllegalArgumentException.class, () -> buy(List.of()));
        assertEquals(0, openWallet().wallet().balance());
    }

    @Test
    public void theHetHanKhongMuaDuocNhungVanNapDuoc() throws Exception {
        issue("A", new ProfileRecord(AN.studentId(), AN.fullName(), AN.birthDate(), AN.className(), AN.faculty(),
                AN.phone(), AN.type(), TODAY.minusDays(1)));
        topUp(100);
        assertTrue(assertThrows(DataException.class, () -> buy(lunch())).getMessage().contains("hết hạn"));
        assertEquals(100, openWallet().wallet().balance());
    }

    // ---- Mất kết nối đúng lúc xui nhất ----

    @Test
    public void rutTheSauKhiDaTruTien() throws Exception {
        issue("A", AN);
        topUp(200);
        tray.pullCardAfter(PAY);
        CardOpException lost = assertThrows(CardOpException.class, () -> buy(lunch()));
        assertEquals(CardOpException.Kind.DISCONNECTED, lost.kind());

        insert("A");
        Ledger.Opened opened = openWallet();
        assertEquals("tiền đã trừ thật", 160, opened.wallet().balance());
        TxRow settled = opened.settled().get(0);
        assertEquals(Status.CONFIRMED, settled.status());
        assertEquals(Type.PAY, settled.type());
        assertFalse("mất biên nhận, chỉ còn lịch sử trên thẻ", settled.signed());
        assertEquals("hóa đơn vẫn tìm lại được", 40, backend.orders().ofTransaction(settled.id()).total());
        assertTrue(opened.alerts().isEmpty());
        assertTrue("đối soát một lần là xong", openWallet().settled().isEmpty());
        assertEquals(40, backend.reports().report(TODAY, TODAY).summary().revenue());
    }

    /** Có thứ nằm giữa thẻ và phần mềm sửa số trên biên nhận: chữ ký lệch, sổ không ghi theo số sai. */
    @Test
    public void bienNhanBiSuaTrenDuongTruyen() throws Exception {
        issue("A", AN);
        topUp(200);
        useFlaky(PAY, apdu -> { }, reply -> reply[1] = (byte) 200);   // số dư 160 bị sửa thành 200
        CardOpException e = assertThrows(CardOpException.class, () -> buy(lunch()));
        assertEquals(CardOpException.Kind.NOT_TRUSTED, e.kind());
        Ledger.Opened opened = openWallet();
        assertEquals("sổ lấy theo lịch sử trên thẻ", Integer.valueOf(160), opened.settled().get(0).balance());
        assertTrue(opened.alerts().isEmpty());
    }

    @Test
    public void rutTheTruocKhiTruTien() throws Exception {
        issue("A", AN);
        topUp(200);
        useFlaky(PAY, apdu -> {
            throw new CardOpException(CardOpException.Kind.DISCONNECTED, "mất kết nối");
        }, reply -> { });
        assertThrows(CardOpException.class, () -> buy(lunch()));
        Ledger.Opened opened = openWallet();
        assertEquals(200, opened.wallet().balance());
        assertEquals(Status.FAILED, opened.settled().get(0).status());
        assertTrue(opened.alerts().isEmpty());
        assertEquals("trả lại được bình thường", 160, buy(lunch()).receipt().balance());
    }

    /** Giao dịch treo chưa tới thẻ, rồi máy khác dùng mất đúng số counter đó: không được nhận nhầm. */
    @Test
    public void giaoDichTreoKhongNhanNhamCuaMayKhac() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(200);
        useFlaky(PAY, apdu -> {
            throw new CardOpException(CardOpException.Kind.DISCONNECTED, "mất kết nối");
        }, reply -> { });
        assertThrows(CardOpException.class, () -> buy(lunch()));
        enterPin();
        byte[] id = IssuanceService.cardIdBytes(Long.parseLong(card.cardId()));
        desk.run(s -> new WalletService(s).pay(id, row(card).publicKey(), 15, TODAY));
        Ledger.Opened opened = openWallet();
        assertEquals("đơn 40 chưa hề trừ", Status.FAILED, opened.settled().get(0).status());
        assertEquals("giao dịch 15 của máy khác được chép riêng", 1, opened.alerts().size());
        assertEquals(185, row(card).lastBalance());
    }

    /** Lần trước treo, lần này không mở ví mà mua luôn: đối soát vẫn phải chạy trước khi trừ tiếp. */
    @Test
    public void muaTiepNgaySauLanTreo() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(200);
        tray.pullCardAfter(PAY);
        assertThrows(CardOpException.class, () -> buy(lunch()));
        insert("A");
        assertEquals(120, buy(lunch()).receipt().balance());
        assertEquals(120, row(card).lastBalance());
        assertEquals(80, backend.reports().report(TODAY, TODAY).summary().revenue());
    }

    @Test
    public void rutTheSauKhiDaNapTien() throws Exception {
        issue("A", AN);
        tray.pullCardAfter(TOPUP);
        assertThrows(CardOpException.class, () -> topUp(200));
        insert("A");
        Ledger.Opened opened = openWallet();
        assertEquals(200, opened.wallet().balance());
        assertEquals(Status.CONFIRMED, opened.settled().get(0).status());
        assertEquals(200, backend.reports().report(TODAY, TODAY).summary().topUps());
    }

    // ---- CSDL hỏng đúng lúc xui nhất ----

    /** Thẻ đã trừ tiền rồi CSDL mới chết: biên nhận phải nằm trong file, CSDL sống lại thì vào sổ. */
    private Done payWhileLedgerIsDown() throws Exception {
        topUp(200);
        useFlaky(PAY, apdu -> { }, reply -> sql("ALTER TABLE transactions RENAME TO transactions_hong"));
        Done out = buy(lunch());
        assertFalse(out.booked());
        assertEquals("khách vẫn trả xong", 160, out.receipt().balance());
        assertTrue(Files.exists(config.folder().resolve(Outbox.FILE)));
        sql("ALTER TABLE transactions_hong RENAME TO transactions");
        assertEquals(Status.PENDING, tx(out.transactionId()).status());
        return out;
    }

    @Test
    public void csdlChetGiuaChungThiLanSauGhiNot() throws Exception {
        IssuedCard card = issue("A", AN);
        Done out = payWhileLedgerIsDown();
        Ledger.Opened opened = openWallet();
        assertTrue(opened.alerts().toString(), opened.alerts().isEmpty());
        assertTrue("ghi từ biên nhận nên còn nguyên chữ ký", tx(out.transactionId()).signed());
        assertEquals(160, row(card).lastBalance());
        assertFalse(Files.exists(config.folder().resolve(Outbox.FILE)));
    }

    @Test
    public void csdlChetGiuaChungRoiMoLaiPhanMem() throws Exception {
        issue("A", AN);
        Done out = payWhileLedgerIsDown();
        backend.close();
        backend = Backend.open(config);
        assertEquals(Status.CONFIRMED, tx(out.transactionId()).status());
        assertTrue(tx(out.transactionId()).signed());
        assertFalse(Files.exists(config.folder().resolve(Outbox.FILE)));
    }

    @Test
    public void bienNhanGhiDoHoacLacGiaoDichKhongLamKet() throws Exception {
        issue("A", AN);
        Files.writeString(config.folder().resolve(Outbox.FILE), "7;160;2;AB CD\n999;1;1;00;" + "AA ".repeat(127) + "AA\n");
        topUp(50);
        assertFalse(Files.exists(config.folder().resolve(Outbox.FILE)));
        assertTrue(backend.audit().latest(5).stream().anyMatch(e -> e.action() == Action.MISMATCH));
    }

    private void sql(String statement) {
        try (Database db = new Database(config, false)) {
            db.update(statement);
        }
    }

    // ---- Đối soát ----

    /** Có người dùng phần mềm khác nạp tiền bằng đúng khóa của trường: sổ không biết, thẻ thì có. */
    @Test
    public void giaoDichLaDuocChepVaoSoVaBaoDong() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(100);
        byte[] id = IssuanceService.cardIdBytes(Long.parseLong(card.cardId()));
        SchoolKeys stolen = SchoolKeys.open(config.folder(), config.keystorePassword());
        enterPin();
        desk.run(s -> new WalletService(s).topUp(id, row(card).publicKey(), 77, TODAY, 1, stolen.signer()));

        Ledger.Opened opened = openWallet();
        assertEquals(1, opened.alerts().size());
        assertTrue(opened.alerts().get(0), opened.alerts().get(0).contains("77.000 đ"));
        assertEquals(177, row(card).lastBalance());
        assertEquals(1, backend.reports().report(TODAY, TODAY).summary().alerts());
        assertTrue("báo một lần", openWallet().alerts().isEmpty());
    }

    @Test
    public void lechSoDuVaCounterThiBaoDong() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(100);
        sql("UPDATE transactions SET balance_after = 90 WHERE card_id = " + card.cardId());
        assertTrue(openWallet().alerts().get(0).contains("trong sổ là 90.000 đ"));
        assertEquals(100, row(card).lastBalance());

        byte[] id = IssuanceService.cardIdBytes(Long.parseLong(card.cardId()));
        SchoolKeys stolen = SchoolKeys.open(config.folder(), config.keystorePassword());
        sql("UPDATE transactions SET balance_after = 100 WHERE card_id = " + card.cardId());
        desk.run(s -> {
            new WalletService(s).setLimit(id, 2000, 1, stolen.signer());
            return null;
        });
        Ledger.Opened opened = openWallet();
        assertEquals(1, opened.alerts().size());
        assertTrue(opened.alerts().get(0).contains("Counter nhảy từ 1 lên 2"));
    }

    /** Chip bị ghi đè lại bản sao cũ thì counter tụt: không cho dùng nữa. */
    @Test
    public void counterTutThiGiuThe() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(100);
        sql("UPDATE cards SET last_counter = 9 WHERE card_id = " + card.cardId());
        CardOpException e = assertThrows(CardOpException.class, this::openWallet);
        assertEquals(CardOpException.Kind.NOT_TRUSTED, e.kind());
        assertThrows(CardOpException.class, () -> buy(lunch()));
        assertThrows(CardOpException.class, () -> topUp(10));
        assertEquals(9, row(card).lastCounter());
        assertEquals(Action.MISMATCH, backend.audit().latest(1).get(0).action());
    }

    // ---- Hạn mức ----

    @Test
    public void hanMuc() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(500);
        enterPin();
        assertEquals(50, desk.run(s -> backend.money().lowerLimit(s, 50)).limit());
        assertEquals(CardOpException.Kind.LIMIT_EXCEEDED,
                assertThrows(CardOpException.class, () -> buy(List.of(line(rice, 2)))).kind());
        enterPin();
        WalletState raised = desk.run(s -> backend.money().setLimit(s, 300));
        assertEquals(300, raised.limit());
        assertEquals("thẻ và sổ cùng counter", raised.counter(), row(card).lastCounter());
        assertEquals(Action.SET_LIMIT, backend.audit().latest(1).get(0).action());
        assertEquals(440, buy(List.of(line(rice, 2))).receipt().balance());
        assertTrue(openWallet().alerts().isEmpty());
    }

    // ---- Cấp lại và vô hiệu ----

    @Test
    public void capLaiTheThiTienTheoSang() throws Exception {
        IssuedCard old = issue("A", AN);
        topUp(200);
        buy(lunch());
        backend.setLost(Long.parseLong(old.cardId()), true);

        IssuedCard fresh = issue("B", AN);
        assertEquals(160, fresh.moved());
        assertEquals(0, fresh.toMove());
        assertEquals(CardRow.Status.REPLACED, row(old).status());
        assertEquals("không chuyển được lần hai", 0, row(old).lastBalance());
        assertEquals(160, row(fresh).lastBalance());
        Ledger.Opened opened = openWallet();
        assertEquals(160, opened.wallet().balance());
        assertTrue(opened.alerts().isEmpty());
        assertThrows("hết tiền để chuyển", DataException.class,
                () -> desk.run(s -> backend.money().transferOldBalance(s)));
        assertEquals("chuyển thẻ không phải tiền mới thu", 200,
                backend.reports().report(TODAY, TODAY).summary().topUps());
        List<TxRow> book = backend.reports().history(Long.parseLong(fresh.cardId()), 10);
        assertEquals("lịch sử đầy đủ cũng gồm cả thẻ cũ", List.of(Type.TRANSFER, Type.PAY, Type.TOPUP),
                book.stream().map(TxRow::type).toList());
        assertEquals("biểu đồ của chủ thẻ gồm cả thẻ cũ", 40,
                backend.reports().weeklySpending(Long.parseLong(fresh.cardId()), TODAY, 4).get(3).amount());
        assertEquals("thẻ cũ nhặt lại được cũng vô dụng", Kind.REPLACED, insert("A").verdict().kind());
    }

    @Test
    public void rutTheLucDangChuyenSoDu() throws Exception {
        issue("A", AN);
        topUp(200);
        insert("B");
        tray.pullCardAfter(TOPUP);
        IssuedCard fresh = desk.run(s -> backend.issuance().issue(s, AN, new byte[0], "123456".toCharArray()));
        assertEquals("cấp thẻ vẫn thành công", CardRow.Status.ACTIVE, row(fresh).status());
        assertEquals(200, fresh.toMove());
        insert("B");
        enterPin();
        assertThrows("thật ra đã sang rồi, không được chuyển thêm lần nữa", DataException.class,
                () -> desk.run(s -> backend.money().transferOldBalance(s)));
        assertEquals(200, openWallet().wallet().balance());
    }

    /** Thẻ bị rút đúng lúc trả tiền rồi mất luôn: không ai biết đã trừ chưa, phải để người xem lại. */
    @Test
    public void theCuMatKhiConGiaoDichTreoThiBaoDong() throws Exception {
        IssuedCard old = issue("A", AN);
        topUp(200);
        tray.pullCardAfter(PAY);
        assertThrows(CardOpException.class, () -> buy(lunch()));
        backend.setLost(Long.parseLong(old.cardId()), true);
        assertEquals(200, issue("B", AN).moved());
        var alert = backend.audit().latest(5).stream().filter(e -> e.action() == Action.MISMATCH).findFirst().orElseThrow();
        assertEquals(Long.valueOf(old.cardId()), alert.cardId());
        assertTrue(alert.detail(), alert.detail().contains("40.000 đ"));
    }

    @Test
    public void voHieuRoiCapLai() throws Exception {
        IssuedCard old = issue("A", AN);
        topUp(120);
        backend.terminate(desk);
        assertEquals(CardRow.Status.TERMINATED, row(old).status());
        assertEquals(Action.TERMINATE, backend.audit().latest(1).get(0).action());
        assertEquals("chính chip báo là đã chết", Kind.TERMINATED, insert("A").verdict().kind());
        assertThrows(CardOpException.class, () -> topUp(10));
        assertEquals(120, issue("B", AN).moved());
    }

    @Test
    public void voHieuDuocTheBaoMatNhungKhongDuocTheLa() throws Exception {
        IssuedCard lost = issue("A", AN);
        backend.setLost(Long.parseLong(lost.cardId()), true);
        assertEquals(Kind.LOST, insert("A").verdict().kind());
        backend.terminate(desk);
        assertEquals(CardRow.Status.TERMINATED, row(lost).status());
        insert("B");
        CardOpException blank = assertThrows(CardOpException.class, () -> backend.terminate(desk));
        assertTrue("phần mềm chặn trước, không để tới lượt thẻ từ chối", blank.getMessage().startsWith("Chỉ vô hiệu được"));
    }

    /** Lệnh tới thẻ rồi mà chưa kịp ghi sổ (hoặc ngược lại) thì thẻ vẫn không dùng được. */
    @Test
    public void soGhiVoHieuMaChipConChay() throws Exception {
        IssuedCard card = issue("A", AN);
        sql("UPDATE cards SET status = 'TERMINATED' WHERE card_id = " + card.cardId());
        assertFalse(insert("A").verdict().kind().usable());
        backend.terminate(desk);
        assertEquals(Kind.TERMINATED, insert("A").verdict().kind());
    }

    // ---- Đăng nhập và phân quyền ----

    @Test
    public void lanDauPhaiTaoQuanTri() {
        assertThrows("chỉ một lần", DataException.class, () -> backend.access().createFirstAdmin("ke2", "Mat-khau-2"));
        backend.access().logout();
        assertThrows(DataException.class, () -> backend.access().login("quantri", "sai"));
        assertEquals(Action.LOGIN_FAILED, backend.audit().latest(1).get(0).action());
        assertNull(backend.access().current());
        assertEquals("quantri", backend.access().login(" quantri ", "Mat-khau-1").username());
        assertEquals("quantri", backend.audit().latest(1).get(0).staff());
    }

    @Test
    public void taiKhoanKhongHopLe() {
        Access access = backend.access();
        assertThrows(IllegalArgumentException.class, () -> access.create("ab", "Mat-khau-1", Role.CASHIER));
        assertThrows(IllegalArgumentException.class, () -> access.create("cô lan", "Mat-khau-1", Role.CASHIER));
        assertThrows(IllegalArgumentException.class, () -> access.create("lan", "ngan", Role.CASHIER));
        assertThrows(IllegalArgumentException.class, () -> access.create("QuanTri", "Mat-khau-1", Role.CASHIER));
        access.create("lan", "Mat-khau-1", Role.CASHIER);
        Staff lan = access.staff().stream().filter(s -> s.username().equals("lan")).findFirst().orElseThrow();
        access.setPassword(lan, "Mat-khau-moi");
        access.logout();
        assertThrows(DataException.class, () -> access.login("lan", "Mat-khau-1"));
        assertEquals(Role.CASHIER, access.login("lan", "Mat-khau-moi").role());
    }

    /** Chặn ngay ở dịch vụ: giấu nút trên màn hình thôi thì không gọi là phân quyền. */
    @Test
    public void thuNganChiBanHang() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(200);
        backend.access().create("lan", "Mat-khau-1", Role.CASHIER);
        backend.access().logout();
        assertThrows("chưa đăng nhập thì không bán", DataException.class, () -> buy(lunch()));
        backend.access().login("lan", "Mat-khau-1");
        Done out = buy(lunch());
        assertEquals("lan", backend.orders().ofTransaction(out.transactionId()).cashier());

        long id = Long.parseLong(card.cardId());
        ProfileRecord edited = AN;
        List<ThrowingStep> forbidden = List.of(() -> topUp(10),
                () -> desk.run(s -> backend.money().setLimit(s, 500)),
                () -> desk.run(s -> backend.money().transferOldBalance(s)),
                () -> desk.run(s -> backend.holders().update(s, edited)),
                () -> backend.readPuk(id), () -> backend.setLost(id, true), () -> backend.terminate(desk),
                () -> backend.saveMenuItem(rice), () -> backend.reports().report(TODAY, TODAY),
                () -> backend.access().staff(), () -> backend.access().create("x-y", "Mat-khau-1", Role.ADMIN),
                () -> issue("B", BINH));
        for (ThrowingStep step : forbidden) {
            DataException e = assertThrows(DataException.class, step::run);
            assertTrue(e.getMessage(), e.getMessage().contains("không có quyền"));
        }
    }

    private interface ThrowingStep {
        void run() throws Exception;
    }

    // ---- Thực đơn và báo cáo ----

    @Test
    public void suaThucDon() throws Exception {
        backend.saveMenuItem(new MenuItem(0, "Xôi", 15, "Ăn nhẹ", true));
        assertEquals(9, backend.menu().size());
        issue("A", AN);
        topUp(200);
        Done out = buy(lunch());
        backend.saveMenuItem(new MenuItem(rice.id(), "Cơm gà", 45, "Món chính", false));
        assertEquals(45, dish("Cơm gà").price());
        assertFalse(dish("Cơm gà").available());
        assertEquals("hóa đơn cũ giữ giá lúc bán", 40, backend.orders().ofTransaction(out.transactionId()).total());
        assertEquals(30, backend.orders().ofTransaction(out.transactionId()).lines().stream()
                .filter(l -> l.itemId() == rice.id()).findFirst().orElseThrow().unitPrice());
    }

    @Test
    public void baoCaoVaExcel() throws Exception {
        backend.saveMenuItem(new MenuItem(tea.id(), "Trà & chanh <đá>", tea.price(), tea.category(), true));
        issue("A", AN);
        topUp(200);
        buy(lunch());
        buy(List.of(line(tea, 3)));
        issue("B", BINH);
        topUp(100);
        buy(List.of(line(rice, 2)));
        assertThrows("đơn bị thẻ từ chối không được lọt vào báo cáo", CardOpException.class,
                () -> buy(List.of(line(rice, 3))));

        LocalDate from = TODAY.minusDays(6);
        Report r = backend.reports().report(from, TODAY);
        assertEquals(115, r.summary().revenue());
        assertEquals(3, r.summary().payments());
        assertEquals(300, r.summary().topUps());
        assertEquals(7, r.days().size());
        assertEquals(new DayTotal(TODAY, 115), r.days().get(6));
        assertEquals(0, r.days().get(0).amount());
        assertEquals("Trà & chanh <đá>", r.items().get(0).name());
        assertEquals(5, r.items().get(0).qty());
        assertEquals(90, r.items().get(1).amount());
        assertEquals(3, r.cashiers().get(0).orders());
        assertEquals(0, backend.reports().report(from, TODAY.minusDays(1)).summary().revenue());

        Path file = files.getRoot().toPath().resolve("bao-cao.xlsx");
        backend.reports().export(r, file);
        try (ZipFile zip = new ZipFile(file.toFile())) {
            assertNotNull(zip.getEntry("[Content_Types].xml"));
            String days = text(zip, 1);
            assertTrue(days, days.contains("<v>115000</v>"));
            assertTrue(text(zip, 2).contains("Trà &amp; chanh &lt;đá&gt;"));
            for (var entry : Collections.list(zip.entries())) {   // Excel chỉ mở file khi mọi XML bên trong đúng chuẩn
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.getInputStream(entry));
            }
            assertTrue(text(zip, 3).contains("quantri"));
            String all = text(zip, 4);
            assertTrue(all, all.contains("<v>-40000</v>") && all.contains("Nạp tiền"));
            assertEquals("tiêu đề và 5 giao dịch", 6, all.split("<row ").length - 1);
        }
    }

    private static String text(ZipFile zip, int sheet) throws Exception {
        try (InputStream in = zip.getInputStream(zip.getEntry("xl/worksheets/sheet" + sheet + ".xml"))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void chiTieuTheoTuan() throws Exception {
        IssuedCard card = issue("A", AN);
        topUp(200);
        Done out = buy(lunch());
        LocalDate wednesday = LocalDate.of(2026, 12, 30);
        sql("UPDATE transactions SET tx_day = DATE '2026-12-21' WHERE id = " + out.transactionId());
        assertEquals(List.of(new DayTotal(LocalDate.of(2026, 12, 14), 0), new DayTotal(LocalDate.of(2026, 12, 21), 40),
                        new DayTotal(LocalDate.of(2026, 12, 28), 0)),
                backend.reports().weeklySpending(Long.parseLong(card.cardId()), wednesday, 3));
    }

    /** CSDL tạo từ đợt 2 chưa có cột số dư: mở bằng bản mới là tự thêm, dữ liệu cũ còn nguyên. */
    @Test
    public void moCsdlCuaDotHai() throws Exception {
        IssuedCard card = issue("A", AN);
        for (String table : List.of("order_items", "orders", "menu_items", "transactions")) {
            sql("DROP TABLE " + table);
        }
        sql("ALTER TABLE cards DROP COLUMN last_balance");
        backend.close();
        backend = Backend.open(config);
        backend.access().login("quantri", "Mat-khau-1");
        assertEquals(CardRow.Status.ACTIVE, row(card).status());
        desk.setGate(backend.auth());
        insert("A");
        assertEquals(30, topUp(30).receipt().balance());
        assertEquals(30, row(card).lastBalance());
    }

    // ---- Tiền viết ra và gõ vào ----

    @Test
    public void docVaVietSoTien() {
        assertEquals("0 đ", Money.text(0));
        assertEquals("5.000.000 đ", Money.text(5000));
        assertEquals(200, Money.parse("200.000 đ"));
        assertEquals(20, Money.parse(" 20000 "));
        for (String bad : List.of("", "abc", "-5000", "20500", "12345678901")) {
            assertThrows(bad, IllegalArgumentException.class, () -> Money.parse(bad));
        }
    }

    /** Chuyển thẻ A sang một đầu đọc chập chờn. */
    private void useFlaky(int ins, Event before, Event after) throws CardOpException {
        desk.use(null);
        tray = new SimCardService(host.port());
        tray.insert("A");
        desk.use(new Flaky(ins, before, after));
    }

    /** Đầu đọc chập chờn: chen được một việc ngay trước hoặc ngay sau lúc thẻ chạy lệnh {@code ins}, một lần. */
    private final class Flaky implements CardService {
        private int ins;
        private final Event before;
        private final Event after;

        Flaky(int ins, Event before, Event after) {
            this.ins = ins;
            this.before = before;
            this.after = after;
        }

        @Override
        public String name() {
            return "đầu đọc chập chờn";
        }

        @Override
        public boolean isCardPresent() throws CardOpException {
            return tray.isCardPresent();
        }

        @Override
        public void connect() throws CardOpException {
            tray.connect();
        }

        @Override
        public byte[] transmit(byte[] apdu) throws CardOpException {
            if ((apdu[1] & 0xFF) != ins) {
                return tray.transmit(apdu);
            }
            ins = -1;
            before.run(apdu);
            byte[] reply = tray.transmit(apdu);
            after.run(reply);
            return reply;
        }

        @Override
        public void disconnect() {
            tray.disconnect();
        }

        @Override
        public void close() {
            tray.close();
        }
    }

    private interface Event {
        /** @param data lệnh sắp gửi, hoặc câu trả lời vừa nhận; sửa tại chỗ được */
        void run(byte[] data) throws CardOpException;
    }
}
