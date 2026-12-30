package canteen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import org.junit.Test;

/** Đợt 1: tạo, kiểm tra, đổi PIN, giới hạn số lần sai, mở khóa bằng PUK. */
public class PinTest extends AppletTestBase {

    private static Command change(String oldPin, String newPin) {
        return Commands.changePin(oldPin.toCharArray(), newPin.toCharArray());
    }

    private static Command unblock(String puk, String newPin) {
        return Commands.unblockPin(puk.toCharArray(), newPin.toCharArray());
    }

    private void blockPin() {
        assertSw(0x63C2, verify("000000"));
        assertSw(0x63C1, verify("000000"));
        assertSw(0x63C0, verify("000000"));
    }

    @Test
    public void saiBaLanThiKhoa() {
        issue();
        blockPin();
        assertEquals(CardState.PIN_BLOCKED, status().state());
        assertSw("đúng PIN cũng không vào được nữa", 0x6983, verify("123456"));
        assertSw(0x6983, change("123456", "654321"));
        assertSw(0x6983, Commands.logout());
        assertSw(0x6983, Commands.readProfile());
        powerCycle();
        assertSw("rút thẻ không gỡ được khóa", 0x6983, verify("123456"));
    }

    @Test
    public void nhapDungThiDuocThuLaiDuBaLan() {
        issue();
        assertSw(0x63C2, verify("000000"));
        assertSw(0x63C1, verify("000000"));
        assertSw(0x9000, verify("123456"));
        assertEquals(3, status().pinTries());
    }

    /** Rút thẻ ngay sau khi sai không được làm bộ đếm quay về 3. */
    @Test
    public void rutTheKhongLamMoiSoLanThu() {
        issue();
        assertSw(0x63C2, verify("000000"));
        powerCycle();
        assertEquals(2, status().pinTries());
        assertSw(0x63C1, verify("000000"));
        powerCycle();
        assertSw(0x63C0, verify("000000"));
        assertEquals(CardState.PIN_BLOCKED, status().state());
    }

    @Test
    public void phienPinDongKhiRutTheDangXuatHoacNhapSai() {
        issue();
        assertSw(0x6982, Commands.readProfile());
        assertSw(0x9000, verify("123456"));
        assertSw(0x9000, Commands.readProfile());
        powerCycle();
        assertSw(0x6982, Commands.readProfile());
        assertSw(0x9000, verify("123456"));
        assertSw(0x9000, Commands.logout());
        assertSw(0x6982, Commands.readProfile());
        assertSw(0x9000, verify("123456"));
        assertSw(0x63C2, verify("000000"));
        assertSw(0x6982, Commands.readProfile());
        assertSw(0x9000, verify("123456"));
        assertSw("chọn lại applet là phiên mới", 0x9000, Commands.select());
        assertSw(0x6982, Commands.readProfile());
    }

    @Test
    public void doiPin() {
        issue();
        assertSw(0x9000, change("123456", "654321"));
        assertSw("đổi xong phải nhập lại PIN", 0x6982, Commands.readProfile());
        assertSw(0x63C2, verify("123456"));
        assertSw(0x9000, verify("654321"));
        powerCycle();
        assertSw(0x9000, verify("654321"));
    }

    @Test
    public void doiPinSaiPinCuCungTinhLuotThu() {
        issue();
        assertSw(0x63C2, change("000000", "654321"));
        assertSw(0x63C1, change("000000", "654321"));
        assertSw(0x63C0, change("000000", "654321"));
        assertSw(0x6983, change("123456", "654321"));
    }

    @Test
    public void moKhoaBangPuk() {
        issue();
        blockPin();
        assertSw(0x63C4, unblock("00000000", "654321"));
        assertSw(0x9000, unblock("87654321", "654321"));
        assertEquals(CardState.ACTIVE, status().state());
        assertEquals(3, status().pinTries());
        assertEquals("đúng PUK thì lượt PUK đầy lại", 5, status().pukTries());
        assertSw("mở khóa xong vẫn phải nhập PIN", 0x6982, Commands.readProfile());
        assertSw(0x63C2, verify("123456"));
        assertSw(0x9000, verify("654321"));
        assertSw("dữ liệu còn nguyên", 0x9000, Commands.readProfile());
        assertEquals(Codec.hex(AN.toBytes()), Codec.hex(data));
    }

    @Test
    public void quenPinThiDungPukDuChuaBiKhoa() {
        issue();
        assertSw(0x9000, unblock("87654321", "111111"));
        assertSw(0x9000, verify("111111"));
    }

    @Test
    public void saiPukNamLanThiVoHieu() {
        issue();
        blockPin();
        for (int left = 4; left >= 0; left--) {
            assertSw(0x63C0 | left, unblock("00000000", "654321"));
        }
        assertEquals(CardState.TERMINATED, status().state());
        assertSw(0x6985, unblock("87654321", "654321"));
        assertSw(0x6985, verify("123456"));
        assertSw(0x6985, Commands.readProfile());
        powerCycle();
        assertEquals(CardState.TERMINATED, status().state());
    }

    @Test
    public void theTrangHoacVoHieuKhongNhanLenhPin() throws Exception {
        assertSw(0x6985, verify("123456"));
        assertSw(0x6985, change("123456", "654321"));
        assertSw(0x6985, unblock("87654321", "654321"));
        assertSw(0x6985, Commands.logout());
        issue();
        assertSw(0x9000, terminate(ID, 0));
        assertSw(0x6985, verify("123456"));
        assertSw(0x6985, unblock("87654321", "654321"));
    }

    @Test
    public void saiDinhDangKhongMatLuotThu() {
        issue();
        assertSw(0x6700, Codec.unhex("80 20 00 00 05 31 32 33 34 35"));
        assertSw(0x6700, Codec.unhex("80 20 00 00 07 31 32 33 34 35 36 37"));
        assertSw(0x6700, Codec.unhex("80 20 00 00"));
        assertSw(0x6A80, Codec.unhex("80 20 00 00 06 31 32 33 34 35 41"));
        assertSw(0x6A86, Codec.unhex("80 20 00 01 06 31 32 33 34 35 36"));
        assertSw(0x6700, Codec.unhex("80 21 00 00 06 31 32 33 34 35 36"));
        assertSw("PIN mới có chữ cái", 0x6A80,
                Commands.raw(Codec.unhex("80 21 00 00 0C 31 32 33 34 35 36 31 32 33 34 35 5A")));
        assertSw(0x6700, Codec.unhex("80 22 00 00 08 38 37 36 35 34 33 32 31"));
        assertSw(0x6A86, Codec.unhex("80 23 01 00"));
        assertEquals(3, status().pinTries());
        assertEquals(5, status().pukTries());
        assertSw("PIN không đổi", 0x9000, verify("123456"));
    }

    @Test
    public void ramKhongConPinSauMoiLenh() throws Exception {
        issue();
        byte[] ram = inside("ram");
        for (Command c : new Command[] {verify("123456"), verify("999999"), change("123456", "654321"),
                change("999999", "111111"), unblock("99999999", "111111"), unblock("87654321", "222222")}) {
            send(c);
            assertTrue(c.name(), Codec.hex(ram).replaceAll("[ 0]", "").isEmpty());
        }
    }
}
