package canteen.desktop.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.desktop.data.CardRow;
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
        pick("CT070244");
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

    private String enterPin(String pin) throws Exception {
        type("pin", pin);
        return pressText("Xác nhận");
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

    // ---- Kịch bản demo đợt 1 ----

    @Test
    public void kichBanDemoDot1() throws Exception {
        insert("the-A");
        assertEquals(CardState.BLANK, state());
        String puk = issue(photo());
        assertTrue("PUK 8 số", puk.matches("\\d{8}"));
        assertEquals(CardState.ACTIVE, state());

        // Rút ra cắm lại: chưa nhập PIN thì thẻ từ chối
        press("ejectButton");
        assertNull(state());
        insert("the-A");
        goTo("profile");
        assertTrue(press("readButton").contains("6982"));
        assertEquals("—", ((Label) find("fullName")).getText());

        goTo("pin");
        assertTrue(enterPin("123456").startsWith("PIN đúng"));
        goTo("profile");
        assertEquals("Nguyễn Văn An", ((Label) find("fullName")).getText());
        assertEquals("22/11/2004", ((Label) find("birthDate")).getText());
        assertEquals(120.0, ((ImageView) find("photo")).getImage().getWidth(), 0);

        // Đổi PIN: PIN cũ bị từ chối, PIN mới dùng được
        goTo("change-pin");
        type("oldPin", "123456");
        type("newPin", "654321");
        type("again", "654321");
        assertTrue(pressText("Đổi PIN").startsWith("Đã đổi PIN"));
        goTo("pin");
        assertTrue(enterPin("123456").contains("còn 2 lần"));
        assertTrue(enterPin("654321").startsWith("PIN đúng"));

        // Sai 3 lần thì khóa, mở lại bằng PUK
        assertTrue(enterPin("000000").contains("còn 2 lần"));
        assertTrue(enterPin("000000").contains("còn 1 lần"));
        assertTrue(enterPin("000000").contains("hết lượt"));
        assertEquals(CardState.PIN_BLOCKED, state());
        assertTrue(enterPin("654321").contains("6983"));
        goTo("unblock");
        type("puk", puk);
        type("newPin", "111222");
        type("again", "111222");
        assertTrue(pressText("Mở khóa").startsWith("Đã mở khóa"));
        assertEquals(CardState.ACTIVE, state());
        goTo("pin");
        assertTrue(enterPin("111222").startsWith("PIN đúng"));

        String log = ((TextArea) find("log")).getText();
        for (String secret : new String[] {"36 35 34 33 32 31", "31 31 31 32 32 32", "30 30 30 30 30 30"}) {
            assertFalse("nhật ký không lộ PIN", log.contains(secret));
        }
        assertTrue(log.contains("VERIFY_PIN") && log.contains("63 C2") && log.contains("69 83"));
    }

    // ---- Kịch bản demo đợt 2 ----

    @Test
    public void kichBanDemoDot2() throws Exception {
        assertEquals("CSDL: H2 trong máy", text("database"));
        insert("the-A");
        String puk = issue(photo());
        assertEquals("phát hành xong là thẻ thật", Verdict.Kind.GENUINE, verdict());

        // Đọc trộm: không cần PIN nhưng chỉ thấy bản mã
        goTo("attack");
        press("steal");
        String raw = text("raw");
        assertTrue(raw, raw.startsWith("IV") && raw.contains("Khối ảnh đầu tiên"));
        assertFalse("không lộ mã SV", raw.contains("CT070244") || raw.contains("0912345678"));
        assertTrue("đọc đúng cách thì phải có PIN", press("readNormally").contains("6982"));
        goTo("pin");
        enterPin("123456");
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
        enterPin("654321");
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
        assertTrue("đúng PIN của thẻ giả cũng không được nhận", enterPin("123456").startsWith("Thẻ giả"));
        assertFalse(fx(() -> model.pinOpenProperty().get()));
        insert("the-A");
        assertEquals(Verdict.Kind.GENUINE, verdict());

        // Khóa PIN rồi mở bằng PUK lấy từ CSDL
        for (int i = 0; i < 3; i++) {
            enterPin("000000");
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
        insert("the-A");
        assertEquals(Verdict.Kind.UNCHECKED, verdict());
    }

    @Test
    public void rutTheThiManHinhXoaThongTinCaNhan() throws Exception {
        insert("the-A");
        issue(null);
        goTo("pin");
        enterPin("123456");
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
        assertTrue(enterPin("123456").contains("Mất kết nối"));
        assertNull(state());
        assertTrue("vẫn báo lỗi rõ ràng", enterPin("123456").length() > 0);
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
        for (String screen : new String[] {"issue", "edit", "unblock", "cards", "topup", "report", "pos", "pin", "profile",
                "change-pin", "kiosk", "attack"}) {
            goTo(screen);
            assertNotNull(find("content"));
        }
    }
}
