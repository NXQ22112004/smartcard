package canteen.desktop.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardState;
import canteen.api.Codec;
import canteen.api.ProfileRecord;
import canteen.link.CardService;
import canteen.link.CardSession;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** Kiểm dữ liệu nhập, nén ảnh, cấp mã thẻ. Không cần thẻ và không cần màn hình. */
public class ServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);

    @Rule public TemporaryFolder files = new TemporaryFolder();

    // ---- Thông tin chủ thẻ ----

    private static ProfileForm form(String id, String name, String born, String phone, String expiry) {
        return new ProfileForm(id, name, born, "CT7B", "CNTT", phone, ProfileRecord.Type.STUDENT, expiry);
    }

    private static void rejected(String reason, ProfileForm form) {
        String message = assertThrows(IllegalArgumentException.class, () -> form.toRecord(TODAY)).getMessage();
        assertTrue(message, message.contains(reason));
    }

    @Test
    public void nhanThongTinDung() {
        ProfileRecord p = form(" ct070244 ", "Nguyễn  Văn An", "5/9/2004", "0912 345 678", "30/09/2028").toRecord(TODAY);
        assertEquals("CT070244", p.studentId());
        assertEquals("Nguyễn Văn An", p.fullName());
        assertEquals(LocalDate.of(2004, 9, 5), p.birthDate());
        assertEquals("0912345678", p.phone());
    }

    @Test
    public void tuChoiThongTinSai() {
        String name = "Nguyễn Văn An";
        rejected("Chưa nhập Mã SV", form("  ", name, "5/9/2004", "0912345678", "30/09/2028"));
        rejected("Chưa nhập Họ tên", form("CT1", "", "5/9/2004", "0912345678", "30/09/2028"));
        rejected("không dấu", form("CT07Đ", name, "5/9/2004", "0912345678", "30/09/2028"));
        rejected("tối đa 10", form("CT070244123", name, "5/9/2004", "0912345678", "30/09/2028"));
        rejected("Ngày sinh phải có dạng", form("CT1", name, "2004-09-05", "0912345678", "30/09/2028"));
        rejected("Ngày sinh phải có dạng", form("CT1", name, "31/2/2004", "0912345678", "30/09/2028"));
        rejected("Ngày sinh không hợp lý", form("CT1", name, "1/1/2027", "0912345678", "30/09/2028"));
        rejected("SĐT", form("CT1", name, "5/9/2004", "912345678", "30/09/2028"));
        rejected("sau hôm nay", form("CT1", name, "5/9/2004", "0912345678", "31/12/2026"));
        rejected("muộn nhất", form("CT1", name, "5/9/2004", "0912345678", "18/09/2089"));
        rejected("Họ tên quá dài", form("CT1", "Nguyễn ".repeat(7), "5/9/2004", "0912345678", "30/09/2028"));
    }

    // ---- Ảnh ----

    private static BufferedImage noise(int w, int h) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                image.setRGB(x, y, random.nextInt());
            }
        }
        return image;
    }

    @Test
    public void anhNaoCungNenVuaThe() throws Exception {
        for (int[] size : new int[][] {{1, 1}, {120, 160}, {4000, 300}, {300, 4000}, {3000, 4000}}) {
            byte[] jpeg = PhotoCodec.toCardJpeg(noise(size[0], size[1]));   // nhiễu là loại ảnh khó nén nhất
            assertTrue(size[0] + "x" + size[1] + ": " + jpeg.length, jpeg.length <= 8192);
            BufferedImage back = ImageIO.read(new ByteArrayInputStream(jpeg));
            assertEquals(120, back.getWidth());
            assertEquals(160, back.getHeight());
        }
    }

    @Test
    public void nenTrongSuotThanhTrang() throws Exception {
        byte[] jpeg = PhotoCodec.toCardJpeg(new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB));
        Color c = new Color(ImageIO.read(new ByteArrayInputStream(jpeg)).getRGB(60, 80));
        assertTrue(c.toString(), c.getRed() > 250 && c.getGreen() > 250 && c.getBlue() > 250);
    }

    @Test
    public void xoayPhai() {
        BufferedImage image = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF0000);   // góc trên trái
        BufferedImage turned = PhotoCodec.rotate(image);
        assertEquals(2, turned.getWidth());
        assertEquals(4, turned.getHeight());
        assertEquals("sang góc trên phải", 0xFFFF0000, turned.getRGB(1, 0));
    }

    @Test
    public void docFile() throws Exception {
        File big = files.newFile("lon.png");
        ImageIO.write(new BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB), "png", big);
        BufferedImage read = PhotoCodec.read(big);
        assertTrue("ảnh lớn được thu bớt", read.getWidth() < 1300);
        assertEquals(4.0 / 3, (double) read.getWidth() / read.getHeight(), 0.01);
        File text = files.newFile("khong-phai-anh.jpg");
        Files.writeString(text.toPath(), "xin chào");
        assertThrows(IllegalArgumentException.class, () -> PhotoCodec.read(text));
    }

    // ---- Khác ----

    @Test
    public void maTheTheoGioPhatHanh() {
        long id = new IssuanceService(null, null, null, null).nextCardId(LocalDateTime.of(2026, 12, 31, 8, 5, 9));
        assertEquals(20261231080509L, id / 1000);
        assertTrue(id > 0);
    }

    /** Thẻ bị rút giữa chừng rồi cắm lại: lần gọi sau phải tự mở phiên mới, không kẹt ở phiên cũ. */
    @Test
    public void matKetNoiThiLanSauTuMoLai() throws Exception {
        FakeReader reader = new FakeReader();
        try (CardDesk desk = new CardDesk()) {
            desk.setGate(session -> new Verdict(Verdict.Kind.GENUINE, ""));
            desk.use(reader);
            assertEquals(CardState.ACTIVE, desk.connect().status().state());
            reader.pulled = true;
            assertEquals(Kind.DISCONNECTED,
                    assertThrows(CardOpException.class, () -> desk.run(CardSession::status)).kind());
            reader.pulled = false;
            assertEquals(CardState.ACTIVE, desk.run(CardSession::status).state());
            assertEquals("cấp nguồn lại cho thẻ", 2, reader.powered);
        }
        assertTrue(reader.closed);
    }

    /** Đầu đọc giả: có thẻ đang hoạt động, rút ra được bất cứ lúc nào. */
    private static final class FakeReader implements CardService {
        private boolean pulled;
        private boolean closed;
        private int powered;

        @Override public String name() { return "giả"; }

        @Override public boolean isCardPresent() { return !pulled; }

        @Override public void connect() { powered++; }

        @Override public void disconnect() { }

        @Override public void close() { closed = true; }

        @Override
        public byte[] transmit(byte[] apdu) throws CardOpException {
            if (pulled) {
                throw new CardOpException(Kind.DISCONNECTED, "Mất kết nối với thẻ");
            }
            return Codec.unhex(apdu[1] == 0x10 ? "12 01 07 03 05 00 00 00 00 00 00 00 00 00 00 03 E9 90 00" : "90 00");
        }
    }

    @Test
    public void chuaCoDauDocThiBaoRo() {
        CardOpException e = assertThrows(CardOpException.class, () -> new CardDesk().connect());
        assertEquals(Kind.DISCONNECTED, e.kind());
    }
}
