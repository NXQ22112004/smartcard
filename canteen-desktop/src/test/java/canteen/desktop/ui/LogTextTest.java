package canteen.desktop.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LogTextTest {

    @Test
    public void rutGonDongDaiGiuTenLenhVaMaTrangThai() {
        String line = ">> 80 30 02 05 F0" + " AB".repeat(240) + "   WRITE_DATA ảnh";
        assertEquals(">> 80 30 02 05 F0" + " AB".repeat(19) + " … 218 byte … AB AB AB   WRITE_DATA ảnh",
                LogText.shorten(line));
        assertEquals("<<" + " 11".repeat(24) + " … 215 byte … 11 90 00   Thành công (1 ms)",
                LogText.shorten("<<" + " 11".repeat(240) + " 90 00   Thành công (1 ms)"));
    }

    @Test
    public void dongNganVaGhiChuGiuNguyen() {
        for (String line : new String[] {">> 80 10 00 00 00   GET_STATUS", "<< 63 C2   Sai mã, còn 2 lần thử (0 ms)",
                "-- Kết nối thẻ ở Đầu đọc thẻ ảo (card-host)", ">> 80 20" + " **".repeat(28) + "   X"}) {
            assertEquals(line, LogText.shorten(line));
        }
    }
}
