package canteen.desktop.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.MenuRepo.MenuItem;
import canteen.desktop.data.Student;
import canteen.desktop.service.Verdict;
import canteen.host.CardHost;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javax.imageio.ImageIO;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Bấm nút trên giao diện thật, đi trọn đường: màn hình → dịch vụ → TCP → card-host → applet.
 * Cửa sổ không hiện ra. Máy không có màn hình (máy chủ) thì các bài này được bỏ qua.
 */
public class DesktopFlowTest {

    private static boolean toolkit;

    @Rule public TemporaryFolder files = new TemporaryFolder();
    private CardHost host;
    private AppModel model;
    private Parent root;

    @BeforeClass
    public static void startToolkit() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
            toolkit = ready.await(20, TimeUnit.SECONDS);
            Platform.setImplicitExit(false);
        } catch (UnsupportedOperationException | IllegalStateException e) {
            toolkit = false;
        }
    }

    @Before
    public void open() throws Exception {
        Assume.assumeTrue("Cần màn hình để chạy JavaFX", toolkit);
        host = new CardHost(0);
        host.create("the-A");
        host.create("the-B");
        fx(() -> {
            model = new AppModel(host.port(), files.getRoot().toPath().resolve("du-lieu"));
            root = Views.load("main", model);
            new Scene(root, 1180, 780);
            return null;
        });
        until("nối được card-host", () -> model.trayProperty().get() != null && !model.busyProperty().get());
        assertEquals("CSDL mới thì phải tạo quản trị trước", "Tạo tài khoản quản trị đầu tiên", text("title"));
        type("username", "quantri");
        type("password", "Mat-khau-1");
        type("again", "Mat-khau-1");
        assertTrue(press("enter").startsWith("Xin chào quantri"));
    }

    private void login(String name) throws Exception {
        goTo("login");
        type("username", name);
        type("password", "Mat-khau-1");
        assertTrue(press("enter").startsWith("Xin chào " + name));
    }

    @After
    public void close() throws Exception {
        if (host != null) {
            fx(() -> {
                model.close();
                return null;
            });
            host.close();
        }
    }

    // ---- Tiện ích ----

    private interface FxCall<T> {
        T get() throws Exception;
    }

    private static <T> T fx(FxCall<T> call) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(call.get());
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        try {
            return result.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new AssertionError(e.getCause());
        }
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!fx(ok::getAsBoolean)) {
            assertTrue("Chờ quá lâu: " + what, System.nanoTime() < end);
            Thread.sleep(10);
        }
    }

    /** Chờ thẻ làm xong rồi trả về câu thông báo. */
    private String settle() throws Exception {
        until("thẻ rảnh", () -> !model.busyProperty().get());
        return fx(() -> model.noticeProperty().get().text());
    }

    @SuppressWarnings("unchecked")
    private <T extends Node> T find(String id) throws Exception {
        T node = (T) fx(() -> {
            root.applyCss();
            root.layout();
            return root.lookup("#" + id);
        });
        assertNotNull("không có #" + id, node);
        return node;
    }

    private void type(String id, String text) throws Exception {
        TextInputControl field = find(id);
        fx(() -> {
            field.setText(text);
            return null;
        });
    }

    private String press(String id) throws Exception {
        Button button = find(id);
        fx(() -> {
            button.fire();
            return null;
        });
        return settle();
    }

    private String pressText(String text) throws Exception {
        fx(() -> {
            root.applyCss();
            for (Node n : root.lookupAll(".button")) {
                if (n instanceof Button b && text.equals(b.getText())) {
                    b.fire();
                    return null;
                }
            }
            throw new AssertionError("không có nút " + text);
        });
        return settle();
    }

    private void goTo(String screen) throws Exception {
        fx(() -> {
            for (Node n : root.lookupAll(".toggle-button")) {
                if (screen.equals(n.getUserData())) {
                    ((ToggleButton) n).fire();
                    return null;
                }
            }
            throw new AssertionError("menu không có " + screen);
        });
        settle();
    }

    private void insert(String card) throws Exception {
        ComboBox<String> cards = find("cards");
        fx(() -> {
            cards.setValue(card);
            return null;
        });
        press("insertButton");
    }

    private CardState state() throws Exception {
        return fx(() -> model.statusProperty().get() == null ? null : model.statusProperty().get().state());
    }

    /** Phát hành qua đủ 4 bước, trả về PUK hiện trên màn hình. */
    private String issue(File photo) throws Exception {
        return issue("CT070244", photo);
    }

    private String issue(String studentId, File photo) throws Exception {
        pick(studentId);
        press("next");
        if (photo != null) {
            IssueView view = (IssueView) fx(() -> root.lookup("#next").getParent().getParent().getUserData());
            fx(() -> {
                view.loadPhoto(photo);
                return null;
            });
            settle();
        }
        press("next");
        type("pin", "123456");
        type("again", "123456");
        assertEquals("Phát hành xong. Thẻ đã chuyển sang Hoạt động.", press("next"));
        return ((Label) find("resultPuk")).getText();
    }

    /** Chọn một người có sẵn trong CSDL để điền vào form. */
    private void pick(String studentId) throws Exception {
        ComboBox<Student> picker = find("picker");
        until("đọc xong danh sách", () -> !picker.getItems().isEmpty());
        fx(() -> {
            picker.setValue(picker.getItems().stream().filter(p -> p.studentId().equals(studentId)).findFirst().orElseThrow());
            return null;
        });
    }

    private Verdict.Kind verdict() throws Exception {
        return fx(() -> model.verdictProperty().get() == null ? null : model.verdictProperty().get().kind());
    }

    private String text(String id) throws Exception {
        Node node = find(id);
        return node instanceof Label label ? label.getText() : ((TextInputControl) node).getText();
    }

    /** Nhập PIN ở khung dùng chung, màn nào cũng như nhau. */
    private String gate(String pin) throws Exception {
        type("gatePin", pin);
        return press("gateConfirm");
    }

    private File photo() throws Exception {
        BufferedImage image = new BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(200, 100, 700, 700);
        g.dispose();
        File file = files.newFile("anh.png");
        ImageIO.write(image, "png", file);
        return file;
    }

    private void dish(String name) throws Exception {
        fx(() -> {
            for (Node n : root.lookupAll(".dish")) {
                if (((Button) n).getText().startsWith(name)) {
                    ((Button) n).fire();
                    return null;
                }
            }
            throw new AssertionError("thực đơn không có " + name);
        });
    }

    private boolean shown(String id) throws Exception {
        Node node = find(id);
        return fx(() -> {
            for (Node n = node; n != null; n = n.getParent()) {
                if (!n.isVisible()) {
                    return false;
                }
            }
            return true;
        });
    }

    private String slip(String id) throws Exception {
        Parent slip = find(id);
        return fx(() -> slip.lookupAll(".label").stream().map(n -> ((Label) n).getText())
                .distinct().collect(java.util.stream.Collectors.joining("|")));
    }

    // ---- Ba kịch bản dài ----

    @Test
    public void phatHanhDoiPinKhoaVaMoKhoa() throws Exception {
        insert("the-A");
        assertEquals(CardState.BLANK, state());
        String puk = issue(photo());
        assertTrue("PUK 8 số", puk.matches("\\d{8}"));
        assertEquals(CardState.ACTIVE, state());

        // Rút ra cắm lại: màn nào cũng đòi PIN trước khi hiện thông tin
        press("ejectButton");
        assertNull(state());
        insert("the-A");
        for (String screen : new String[] {"wallet", "profile", "edit", "topup", "pin"}) {
            goTo(screen);
            assertTrue(screen, shown("gate"));
        }
        goTo("profile");
        assertFalse(shown("details"));
        assertEquals("—", text("fullName"));

        goTo("pin");
        assertTrue(gate("123456").startsWith("PIN đúng"));
        goTo("profile");
        assertEquals("Nguyễn Văn An", ((Label) find("fullName")).getText());
        assertEquals("22/11/2004", ((Label) find("birthDate")).getText());
        assertEquals(120.0, ((ImageView) find("photo")).getImage().getWidth(), 0);
        assertTrue(press("readButton").startsWith("Đã đọc hồ sơ và"));

        // Đổi PIN: PIN cũ bị từ chối, PIN mới dùng được
        goTo("change-pin");
        type("oldPin", "123456");
        type("newPin", "654321");
        type("again", "654321");
        assertTrue(pressText("Đổi PIN").startsWith("Đã đổi PIN"));
        goTo("pin");
        assertTrue(gate("123456").contains("còn 2 lần"));
        assertTrue(gate("654321").startsWith("PIN đúng"));

        // Sai 3 lần thì khóa, mở lại bằng PUK
        assertTrue(gate("000000").contains("còn 2 lần"));
        assertTrue(gate("000000").contains("còn 1 lần"));
        assertTrue(gate("000000").contains("hết lượt"));
        assertEquals(CardState.PIN_BLOCKED, state());
        assertTrue(gate("654321").contains("6983"));
        goTo("unblock");
        type("puk", puk);
        type("newPin", "111222");
        type("again", "111222");
        assertTrue(pressText("Mở khóa").startsWith("Đã mở khóa"));
        assertEquals(CardState.ACTIVE, state());
        goTo("pin");
        assertTrue(gate("111222").startsWith("PIN đúng"));

        String log = ((TextArea) find("log")).getText();
        for (String secret : new String[] {"36 35 34 33 32 31", "31 31 31 32 32 32", "30 30 30 30 30 30"}) {
            assertFalse("nhật ký không lộ PIN", log.contains(secret));
        }
        assertTrue(log.contains("VERIFY_PIN") && log.contains("63 C2") && log.contains("69 83"));
    }

    @Test
    public void docTromTheGiaSuaHoSoVaBaoMat() throws Exception {
        assertEquals("CSDL: H2 trong máy", text("database"));
        insert("the-A");
        String puk = issue(photo());
        assertEquals("phát hành xong là thẻ thật", Verdict.Kind.GENUINE, verdict());

        // Đọc trộm: không cần PIN nhưng chỉ thấy bản mã
        goTo("attack");
        press("steal");
        String raw = text("raw");
        assertTrue(raw, raw.contains("IV của hồ sơ") && raw.contains("Khối ảnh đầu tiên"));
        assertFalse("không lộ mã SV", raw.contains("CT070244") || raw.contains("0912345678"));
        assertTrue("đọc đúng cách thì phải có PIN", press("readNormally").contains("6982"));
        goTo("pin");
        gate("123456");
        goTo("attack");
        press("readNormally");
        assertTrue(text("plain"), text("plain").contains("CT070244"));

        // Đổi PIN xong dữ liệu vẫn đọc được, bản mã không đổi
        press("steal");
        String before = text("raw");
        goTo("change-pin");
        type("oldPin", "123456");
        type("newPin", "654321");
        type("again", "654321");
        pressText("Đổi PIN");
        goTo("attack");
        press("steal");
        assertEquals("đổi PIN không phải mã hóa lại hồ sơ", before, text("raw"));
        goTo("pin");
        gate("654321");
        goTo("profile");
        assertEquals("Nguyễn Văn An", text("fullName"));

        // Chủ thẻ đổi SĐT, phòng quản lý sửa lớp và gia hạn
        type("newPhone", "0355 998 877");
        assertTrue(press("savePhone").startsWith("Đã đổi SĐT"));
        assertEquals("0355998877", text("phone"));
        goTo("edit");
        assertEquals("Nguyễn Văn An · CT070244", text("owner"));
        assertTrue(press("save").contains("Chưa có gì thay đổi"));
        type("className", "AT19A");
        String expiry = LocalDate.now().plusYears(5).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        type("expiry", expiry);
        assertTrue(press("save").startsWith("Thẻ đã kiểm chữ ký"));
        goTo("profile");
        assertEquals("AT19A", text("className"));
        assertEquals(expiry, text("expiry"));

        // Thẻ giả bị chặn, thẻ thật vẫn dùng được
        goTo("attack");
        assertTrue(press("forge").startsWith("Thẻ giả"));
        assertEquals(Verdict.Kind.FORGED, verdict());
        assertEquals("gia-1", fx(() -> ((ComboBox<?>) root.lookup("#cards")).getValue()));
        goTo("pin");
        assertTrue("đúng PIN của thẻ giả cũng không được nhận", gate("123456").startsWith("Thẻ giả"));
        assertFalse(fx(() -> model.pinOpenProperty().get()));
        insert("the-A");
        assertEquals(Verdict.Kind.GENUINE, verdict());

        // Khóa PIN rồi mở bằng PUK lấy từ CSDL
        for (int i = 0; i < 3; i++) {
            gate("000000");
        }
        goTo("unblock");
        press("fetchPuk");
        assertEquals(puk, text("puk"));
        type("newPin", "111222");
        type("again", "111222");
        assertTrue(pressText("Mở khóa").startsWith("Đã mở khóa"));

        // Báo mất
        goTo("cards");
        settle();
        TableView<CardRow> table = find("table");
        assertEquals(1, (int) fx(() -> table.getItems().size()));
        fx(() -> {
            table.getSelectionModel().select(0);
            return null;
        });
        assertTrue(press("lost").contains("báo mất"));
        assertEquals(Verdict.Kind.LOST, verdict());
        assertEquals("bấm nhầm thì hoàn lại được ngay", "Đã tìm thấy", ((Button) find("lost")).getText());
        assertTrue(press("lost").startsWith("Đã bỏ báo mất"));
        assertEquals(Verdict.Kind.GENUINE, verdict());
    }

    @Test
    public void napTienBanHangXemViVaBaoCao() throws Exception {
        insert("the-A");
        goTo("topup");
        assertTrue(gate("123456").contains("chưa phát hành"));
        goTo("issue");
        issue(photo());
        goTo("topup");
        gate("123456");
        assertEquals("Số dư hiện tại: 0 đ", text("balance"));
        type("amount", "20500");
        assertTrue(press("topUpButton").contains("chẵn nghìn"));
        pressText("200.000");
        assertTrue(press("topUpButton").startsWith("Đã cộng 200.000 đ"));
        assertTrue(slip("receipt"), slip("receipt").contains("Số dư mới|") || slip("receipt").contains("200.000 đ"));
        assertTrue("nạp xong thì thẻ đóng phiên PIN, phải nhập lại", shown("gate"));
        assertFalse(fx(() -> model.pinOpenProperty().get()));

        // Thêm thu ngân rồi đổi người
        goTo("staff");
        type("username", "lan");
        type("password", "Mat-khau-1");
        assertEquals("Đã thêm tài khoản lan", press("addStaff"));
        press("logoutButton");
        login("lan");
        assertFalse("thu ngân không thấy nhóm quản trị", shown("adminNav"));

        // Bán hàng
        dish("Cơm gà");
        dish("Trà đá");
        dish("Trà đá");
        assertEquals("Tổng: 40.000 đ", text("total"));
        press("checkout");
        assertTrue(gate("000000").contains("còn 2 lần"));
        gate("123456");
        assertTrue(shown("confirmPane"));
        assertEquals("Nguyễn Văn An", text("owner"));
        assertNotNull(fx(() -> ((ImageView) root.lookup("#photo")).getImage()));
        assertTrue(press("pay").startsWith("Đã thu 40.000 đ"));
        assertTrue(shown("donePane"));
        String invoice = slip("invoice");
        assertTrue(invoice, invoice.contains("Trà đá × 2") && invoice.contains("160.000 đ") && invoice.contains("lan"));
        press("nextCustomer");
        assertEquals("Tổng: 0 đ", text("total"));

        // Vượt hạn mức: thẻ từ chối, tiền còn nguyên
        dish("Cơm sườn");
        dish("Cơm sườn");
        press("checkout");
        gate("123456");
        assertTrue(text("warning").contains("Vượt hạn mức"));
        assertTrue(press("pay"), press("pay").contains("9403"));
        press("ejectButton");
        assertTrue("rút thẻ thì phải nhập PIN lại", shown("pinPane"));

        // Chủ thẻ tự xem ví và hạ hạn mức
        press("logoutButton");
        insert("the-A");
        goTo("wallet");
        assertFalse("chưa nhập PIN thì không thấy số dư", shown("details"));
        gate("123456");
        assertTrue("nhập PIN ngay tại màn này, không phải sang màn khác", shown("details"));
        assertEquals("160.000 đ", text("balance"));
        assertEquals("40.000 đ", text("spent"));
        assertEquals(2, (int) fx(() -> ((TableView<?>) root.lookup("#history")).getItems().size()));
        fx(() -> {
            ((javafx.scene.control.RadioButton) root.lookup("#fromBook")).fire();
            return null;
        });
        assertEquals(2, (int) fx(() -> ((TableView<?>) root.lookup("#history")).getItems().size()));
        type("newLimit", "500.000");
        assertTrue("tự nâng thì thẻ từ chối", press("lower").contains("9404"));
        type("newLimit", "50.000");
        press("lower");
        assertEquals("50.000 đ", text("limit"));

        // Gian lận
        goTo("attack");
        press("forgeTopUp");
        assertTrue(text("moneyResult"), text("moneyResult").contains("9404"));
        press("replay");
        assertTrue(text("moneyResult"), text("moneyResult").contains("9405"));
        press("steal");
        assertTrue(text("raw").startsWith("Ví tiền"));

        // Báo cáo
        login("quantri");
        goTo("report");
        assertEquals("40.000 đ", text("revenue"));
        assertEquals("200.000 đ", text("topUps"));
        assertEquals("0", text("alerts"));
        ReportView report = (ReportView) fx(() -> root.lookup("#revenue").getParent().getParent().getParent().getUserData());
        File excel = new File(files.getRoot(), "bao cao.xlsx");
        fx(() -> {
            report.exportTo(excel);
            return null;
        });
        assertTrue(settle().startsWith("Đã xuất báo cáo"));
        assertTrue(excel.length() > 2000);
    }

    /** Thẻ bị giật ra đúng lúc trừ tiền: không thu hai lần, không mất hóa đơn. */
    @Test
    public void rutTheDungLucTruTien() throws Exception {
        insert("the-B");
        issue("CT070118", null);
        goTo("cards");   // rời màn phát hành để nó trở về bước đầu
        goTo("issue");
        insert("the-A");
        issue(null);
        goTo("topup");
        gate("123456");
        pressText("200.000");
        press("topUpButton");
        goTo("pos");
        dish("Cơm gà");
        press("checkout");
        gate("123456");
        fx(() -> {
            model.trayProperty().get().pullCardAfter(0x42);
            return null;
        });
        assertTrue(press("pay").contains("ĐỪNG thu lại"));
        assertTrue(shown("pinPane"));

        insert("the-B");
        assertTrue("người khác không trả thay đơn đang dở", gate("123456").contains("không phải thẻ của Nguyễn Văn An"));
        assertTrue(shown("pinPane"));
        insert("the-A");
        assertTrue(gate("123456").contains("ĐÃ trừ 30.000 đ"));
        assertTrue(shown("donePane"));
        assertTrue(slip("invoice").contains("Cơm gà × 1") && slip("invoice").contains("170.000 đ"));
    }

    @Test
    public void capLaiTheVaVoHieu() throws Exception {
        insert("the-A");
        issue(null);
        goTo("topup");
        gate("123456");
        pressText("100.000");
        press("topUpButton");
        goTo("cards");
        press("terminate");
        assertEquals("một lần bấm chưa làm gì", CardState.ACTIVE, state());
        assertEquals("Thẻ đã bị vô hiệu vĩnh viễn", press("terminate"));
        assertEquals(CardState.TERMINATED, state());

        insert("the-B");
        goTo("issue");
        issue(null);
        assertEquals("Đã chuyển 100.000 đ từ thẻ cũ sang.", text("resultMoney"));
        goTo("topup");
        gate("123456");
        assertEquals("Số dư hiện tại: 100.000 đ", text("balance"));
        type("limit", "300.000");
        assertTrue(press("limitButton").startsWith("Hạn mức mới: 300.000 đ"));
        assertTrue("đổi hạn mức xong vẫn ở lại màn này", shown("form"));
    }

    @Test
    public void suaThucDonThiManBanHangDoiTheo() throws Exception {
        goTo("menu");
        TableView<MenuItem> table = find("table");
        fx(() -> {
            table.getSelectionModel().select(table.getItems().stream().filter(m -> m.name().equals("Phở bò"))
                    .findFirst().orElseThrow());
            return null;
        });
        type("price", "45000");
        assertTrue(press("saveDish").startsWith("Đã lưu Phở bò"));
        type("name", "Xôi gấc");
        type("price", "15000");
        assertTrue("thiếu nhóm món", press("saveDish").contains("đủ tên, nhóm"));
        goTo("pos");
        dish("Phở bò");
        assertEquals("Tổng: 45.000 đ", text("total"));
        assertEquals(8, (int) fx(() -> root.lookupAll(".dish").size()));
    }

    @Test
    public void dangNhapSai() throws Exception {
        press("logoutButton");
        assertEquals("Nhân viên đăng nhập", text("title"));
        type("username", "quantri");
        type("password", "sai-mat-khau");
        assertTrue(press("enter").startsWith("Sai tên đăng nhập"));
        assertFalse(shown("adminNav"));
        assertEquals("ô mật khẩu được xóa", "", text("password"));
    }

    @Test
    public void csdlLoiThiBaoRoVaChanThaoTac() throws Exception {
        java.nio.file.Path folder = files.getRoot().toPath().resolve("hong");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("can-tin.properties"),
                "db.url=jdbc:mysql://127.0.0.1:1/khong_co\nkeystore.password=abc12345\n");
        fx(() -> {
            model.close();
            model = new AppModel(host.port(), folder);
            root = Views.load("main", model);
            new Scene(root, 1180, 780);
            return null;
        });
        String notice = settle();
        assertTrue(notice, notice.contains("Lỗi CSDL"));
        assertEquals("CSDL: LỖI", text("database"));
        type("username", "quantri");
        type("password", "Mat-khau-1");
        assertTrue("đăng nhập lúc này phải nói đúng nguyên nhân", press("enter").contains("Lỗi CSDL"));
        insert("the-A");
        assertEquals(Verdict.Kind.UNCHECKED, verdict());
    }

    @Test
    public void rutTheThiManHinhXoaThongTinCaNhan() throws Exception {
        insert("the-A");
        issue(null);
        goTo("pin");
        gate("123456");
        goTo("profile");
        assertEquals("Nguyễn Văn An", ((Label) find("fullName")).getText());
        press("ejectButton");
        assertEquals("—", ((Label) find("fullName")).getText());
        insert("the-B");
        assertEquals("thẻ khác, không dính dữ liệu thẻ trước", CardState.BLANK, state());
        assertFalse(fx(() -> model.pinOpenProperty().get()));
    }

    @Test
    public void nhapThieuHoacSaiThiKhongDongVaoThe() throws Exception {
        assertTrue("chưa cắm thẻ", press("next").contains("cắm một thẻ trắng"));
        insert("the-A");
        assertTrue(press("next").contains("Chưa nhập Mã SV"));
        pick("CT070244");
        type("birthDate", "31/02/2004");
        assertTrue(press("next").contains("Ngày sinh phải có dạng"));
        type("birthDate", "2/1/2004");
        press("next");
        press("next");
        type("pin", "123456");
        type("again", "123457");
        assertTrue(press("next").contains("không giống nhau"));
        type("pin", "12");
        assertTrue(press("next").contains("đúng 6 chữ số"));
        assertEquals("thẻ vẫn trắng tinh", 0, (int) fx(() -> model.statusProperty().get().steps()));
    }

    @Test
    public void theDaPhatHanhThiBaoNgayTuBuocDau() throws Exception {
        insert("the-A");
        issue(null);
        pressText("Phát hành thẻ khác");
        assertEquals("PUK không còn trên màn hình", "", ((Label) find("resultPuk")).getText());
        pick("CT070244");
        assertTrue(press("next").contains("đã phát hành"));
    }

    @Test
    public void matCardHostRoiNoiLai() throws Exception {
        insert("the-A");
        int port = host.port();
        host.close();
        goTo("pin");
        assertTrue(gate("123456").contains("Mất kết nối"));
        assertNull(state());
        assertTrue("vẫn báo lỗi rõ ràng", gate("123456").length() > 0);
        host = new CardHost(port);
        host.create("the-A");
        assertTrue(pressText("Kết nối").startsWith("Đã nối"));
        insert("the-A");
        assertEquals(CardState.BLANK, state());
    }

    @Test
    public void themTheTrangVaoKhay() throws Exception {
        assertTrue(press("newCardButton").contains("the-1"));
        assertTrue(press("newCardButton").contains("the-2"));
        insert("the-2");
        assertEquals(CardState.BLANK, state());
    }

    @Test
    public void moiManHinhDeuMoDuoc() throws Exception {
        for (String screen : new String[] {"issue", "topup", "edit", "unblock", "cards", "menu", "report", "staff", "pos",
                "pin", "wallet", "profile", "change-pin", "attack", "login"}) {
            goTo(screen);
            assertNotNull(find("content"));
        }
    }
}
