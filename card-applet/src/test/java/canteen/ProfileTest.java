package canteen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import org.junit.Test;

/** Ghi hồ sơ và ảnh lúc phát hành, đọc lại sau khi nhập PIN. */
public class ProfileTest extends AppletTestBase {

    @Test
    public void ghiRoiDocLaiDungTungByte() {
        // 1 byte, vừa một khối, lẻ một byte, đúng bội 16, lớn nhất có thể
        for (int length : new int[] {1, 240, 241, 7200, 8191, 8192}) {
            insertBlankCard();
            byte[] photo = photo(length);
            assertSw(0x9000, init());
            assertSw(0x9000, schoolKey());
            assertSw(0x9000, Commands.writeProfile(AN));
            writePhoto(photo);
            assertSw(0x9000, Commands.issueFinish());
            powerCycle();
            assertEquals(length, status().photoLength());
            assertSw(0x9000, verify("123456"));
            assertSw(0x9000, Commands.readProfile());
            assertEquals(AN, ProfileRecord.parse(data));
            assertArrayEquals("ảnh " + length, photo, readPhoto(length));
            assertSw("hết ảnh thì không còn khối nào", 0x6A86, Commands.readPhotoBlock((length + 239) / 240));
        }
    }

    @Test
    public void khongAnhVanPhatHanhDuoc() {
        issue();
        assertSw(0x9000, verify("123456"));
        assertEquals(0, status().photoLength());
        assertSw(0x6A86, Commands.readPhotoBlock(0));
    }

    @Test
    public void docPhaiCoPin() {
        assertSw("thẻ trắng", 0x6985, Commands.readProfile());
        issue();
        assertSw(0x6982, Commands.readProfile());
        assertSw(0x6982, Commands.readPhotoBlock(0));
        assertEquals("bị từ chối thì không lộ byte nào", 0, data.length);
    }

    @Test
    public void ghiPhaiSauInitVaTruocFinish() {
        assertSw(0x6985, Commands.writeProfile(AN));
        assertSw(0x6985, block(photo(240), 0));
        issue();
        assertSw(0x6982, Commands.writeProfile(AN));
        assertSw(0x9000, verify("123456"));
        assertSw("có PIN mà thiếu chữ ký trường cũng không tự sửa hồ sơ được", 0x6700, Commands.writeProfile(AN));
        assertSw("có PIN cũng không tự thay ảnh được", 0x6985, block(photo(240), 0));
        assertSw(0x6985, Commands.commitPhoto(16));
    }

    @Test
    public void khoiAnhPhaiLienMach() {
        assertSw(0x9000, init());
        byte[] p = photo(960);
        assertSw("bỏ khối 0", 0x6985, block(p, 1));
        assertSw(0x9000, block(p, 0));
        assertSw("nhảy cóc", 0x6985, block(p, 2));
        assertSw("chốt dài hơn phần đã ghi", 0x6A80, Commands.commitPhoto(241));
        assertSw("chốt bỏ sót khối đã ghi", 0x6A80, Commands.commitPhoto(224));
        assertSw(0x6A80, Commands.commitPhoto(0));
        assertSw(0x9000, block(p, 1));
        assertSw(0x9000, Commands.commitPhoto(480));
        assertEquals(480, status().photoLength());
        assertSw(0x9000, block(p, 0));
        assertEquals("ghi lại từ đầu thì ảnh cũ mất hiệu lực", 0, status().photoLength());
    }

    @Test
    public void rutTheGiuaLucGhiAnh() {
        assertSw(0x9000, init());
        byte[] p = photo(480);
        assertSw(0x9000, block(p, 0));
        powerCycle();
        assertEquals(0, status().photoLength());
        assertSw("không ghi tiếp dở dang", 0x6985, block(p, 1));
        assertSw("khóa dữ liệu trong RAM đã mất: phải làm lại từ INIT", 0x6985, block(p, 0));
        assertSw(0x6985, Commands.writeProfile(AN));
        assertSw(0x9000, init());
        writePhoto(p);
        assertEquals(480, status().photoLength());
        assertSw(0x9000, init());
        assertEquals("làm lại INIT là bỏ hết hồ sơ và ảnh cũ", CardStatus.STEP_INIT, status().steps());
        assertEquals(0, status().photoLength());
    }

    @Test
    public void saiDinhDang() {
        assertSw(0x9000, init());
        String full = " 00".repeat(240);
        assertSw(0x6700, Codec.unhex("80 30 01 00 6F" + " 00".repeat(111)));
        assertSw(0x6700, Codec.unhex("80 30 01 00 71" + " 00".repeat(113)));
        assertSw(0x6A86, Codec.unhex("80 30 01 01 70" + " 00".repeat(112)));
        assertSw(0x6A86, Codec.unhex("80 30 00 00 10" + " 00".repeat(16)));
        assertSw(0x6A86, Codec.unhex("80 30 04 00 10" + " 00".repeat(16)));
        assertSw("không chia hết cho 16", 0x6700, Commands.raw(Codec.unhex("80 30 02 00 0F" + " 00".repeat(15))));
        assertSw(0x6700, Codec.unhex("80 30 02 00"));
        assertSw(0x6700, Codec.unhex("80 30 02 00 FF" + " 00".repeat(255)));
        assertSw(0x6A86, Codec.unhex("80 30 02 23 F0" + full));
        // khối 137 × 240 tràn số short thành âm: phải bị chặn trước khi nhân
        for (int b : new int[] {0x23, 0x89, 0xFF}) {
            assertSw(0x6A86, Codec.unhex(String.format("80 30 02 %02X F0", b) + full));
        }
        assertEquals(CardStatus.STEP_INIT, status().steps());
    }

    @Test
    public void khoiCuoiKhongDuocTranMang() {
        assertSw(0x9000, init());
        byte[] p = photo(8192);
        for (int b = 0; b < 34; b++) {
            assertSw(0x9000, block(p, b));
        }
        assertSw("khối 34 chỉ còn chỗ cho 32 byte", 0x6700, Codec.unhex("80 30 02 22 30" + " 00".repeat(48)));
        assertSw(0x9000, block(p, 34));
        assertSw(0x9000, Commands.commitPhoto(8192));
    }

    private void assertSw(String why, int expected, byte[] apdu) {
        assertEquals(why, String.format("%04X", expected), String.format("%04X", send(apdu)));
    }

    @Test
    public void docSaiThamSo() {
        issue();
        assertSw(0x9000, verify("123456"));
        assertSw(0x6A86, Codec.unhex("80 31 00 00 00"));
        assertSw(0x6A86, Codec.unhex("80 31 03 00 00"));
        assertSw(0x6A86, Codec.unhex("80 31 01 01 00"));
        assertSw(0x6A86, Codec.unhex("80 31 02 FF 00"));
    }
}
