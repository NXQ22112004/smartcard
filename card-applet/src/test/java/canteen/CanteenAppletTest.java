package canteen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.SignedMessages;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javacard.framework.OwnerPIN;
import org.junit.Test;

/** Vòng đời thẻ: phát hành, vô hiệu, khóa RSA, lệnh sai định dạng. */
public class CanteenAppletTest extends AppletTestBase {

    // ---- Vòng đời ----

    @Test
    public void theTrang() {
        assertEquals(new CardStatus(Commands.PROTOCOL_VERSION, CardState.BLANK, 0, 3, 5, 0, 0, "0000000000000000"), status());
    }

    @Test
    public void phatHanhDuCacBuoc() {
        issue();
        assertEquals(new CardStatus(Commands.PROTOCOL_VERSION, CardState.ACTIVE, 7, 3, 5, 0, 0, "00000000000003E9"), status());
        powerCycle();
        assertEquals("rút thẻ không mất dữ liệu", CardState.ACTIVE, status().state());
    }

    @Test
    public void daPhatHanhThiTuChoiMoiLenhPhatHanh() {
        issue();
        assertSw(0x6985, init());
        assertSw(0x6985, schoolKey());
        assertSw(0x6985, Commands.issueFinish());
        assertEquals("mã thẻ giữ nguyên", "00000000000003E9", status().cardId());
    }

    @Test
    public void phaiDungThuTu() {
        assertSw(0x6985, Commands.issueFinish());
        assertSw(0x6985, schoolKey());
        assertSw(0x6985, Commands.getPublicKey());
        assertSw(0x9000, init());
        assertSw(0x6985, Commands.issueFinish());
        assertSw(0x9000, schoolKey());
        assertSw("chưa có hồ sơ thì chưa hoạt động", 0x6985, Commands.issueFinish());
        assertEquals(CardState.BLANK, status().state());
    }

    @Test
    public void rutTheGiuaChungThiLamTiepHoacLamLai() {
        assertSw(0x9000, init());
        powerCycle();
        assertTrue(status().hasStep(CardStatus.STEP_INIT));
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, init());
        assertEquals("làm lại INIT thì phải nạp lại khóa trường", CardStatus.STEP_INIT, status().steps());
        assertSw(0x6985, Commands.issueFinish());
        assertSw(0x9000, Commands.writeProfile(AN));
        assertSw(0x9000, schoolKey());
        assertEquals("nạp lại khóa trường không làm mất bước hồ sơ", 7, status().steps());
        assertSw(0x9000, Commands.issueFinish());
    }

    @Test
    public void voHieuBangChuKyTruong() throws Exception {
        assertSw(0x6985, terminate(ID, 0));
        issue();
        assertSw(0x9000, terminate(ID, 0));
        assertEquals(CardState.TERMINATED, status().state());
        powerCycle();
        assertEquals(CardState.TERMINATED, status().state());
        assertSw(0x6985, terminate(ID, 0));
        assertSw(0x6985, init());
    }

    @Test
    public void chuKyGiaBiTuChoi() throws Exception {
        issue();
        KeyPair attacker = newKeys(1024);
        byte[] message = SignedMessages.terminate(ID, 0);
        assertSw(0x9404, Commands.terminate(new byte[128]));
        assertSw(0x9404, Commands.terminate(sign(attacker.getPrivate(), message)));
        assertSw(0x9404, terminate(Codec.unhex("00 00 00 00 00 00 03 EA"), 0));
        assertSw(0x9404, terminate(ID, 1));
        assertSw("chữ ký cho lệnh khác", 0x9404,
                Commands.terminate(sign(school.getPrivate(), SignedMessages.raiseLimit(ID, 0, 0))));
        assertEquals(CardState.ACTIVE, status().state());
    }

    @Test
    public void trangThaiKhoaSuyRaTuBoDem() throws Exception {
        issue();
        byte[] wrong = "000000".getBytes();
        for (int i = 0; i < 3; i++) {
            this.<OwnerPIN>inside("pin").check(wrong, (short) 0, (byte) 6);
        }
        assertEquals(CardState.PIN_BLOCKED, status().state());
        assertEquals(0, status().pinTries());
        powerCycle();
        assertEquals(CardState.PIN_BLOCKED, status().state());
        for (int i = 0; i < 5; i++) {
            this.<OwnerPIN>inside("puk").check("00000000".getBytes(), (short) 0, (byte) 8);
        }
        assertEquals("sai PUK 5 lần thì vô hiệu", CardState.TERMINATED, status().state());
    }

    @Test
    public void pinVaPukLuuDungGiaTri() throws Exception {
        issue();
        assertTrue(this.<OwnerPIN>inside("pin").check("123456".getBytes(), (short) 0, (byte) 6));
        assertTrue(this.<OwnerPIN>inside("puk").check("87654321".getBytes(), (short) 0, (byte) 8));
        powerCycle();
        assertTrue("rút thẻ thì phải nhập lại PIN", !this.<OwnerPIN>inside("pin").isValidated());
    }

    // ---- Khóa RSA ----

    @Test
    public void khoaCuaTheHopLeVaKhacNhau() throws Exception {
        Set<BigInteger> seen = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            assertSw(0x9000, init());
            assertSw(0x9000, Commands.getPublicKey());
            assertEquals(131, data.length);
            BigInteger n = new BigInteger(1, Arrays.copyOf(data, 128));
            BigInteger e = new BigInteger(1, Arrays.copyOfRange(data, 128, data.length));
            KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n, e));
            assertEquals(1024, n.bitLength());
            assertEquals(BigInteger.valueOf(65537), e);
            assertTrue("mỗi lần phát hành một khóa mới", seen.add(n));
        }
    }

    // ---- Lệnh sai ----

    @Test
    public void saiDinhDang() {
        byte[] ok = init().toBytes();
        assertSw(0x6700, Codec.unhex("80 11 00 00 15" + " 31".repeat(21)));
        assertSw(0x6700, Codec.unhex("80 11 00 00 17" + " 31".repeat(23)));
        assertSw(0x6700, Codec.unhex("80 11 00 00"));
        byte[] letter = ok.clone();
        letter[13] = 'A';
        assertSw(0x6A80, letter);
        byte[] pukLetter = ok.clone();
        pukLetter[26] = '/';
        assertSw(0x6A80, pukLetter);
        assertSw(0x6E00, Codec.unhex("90 10 00 00 00"));
        assertSw(0x6E00, Codec.unhex("00 10 00 00 00"));
        for (int ins : new int[] {0x10, 0x11, 0x13, 0x14}) {
            byte[] p2 = ins == 0x11 ? ok.clone() : new byte[] {(byte) 0x80, (byte) ins, 0, 1};
            p2[3] = 1;
            assertSw(0x6A86, p2);
        }
        assertEquals("lệnh sai không làm thẻ đổi trạng thái", 0, status().steps());
    }

    @Test
    public void khoaTruongSaiDoDai() {
        assertSw(0x9000, init());
        assertSw(0x6700, Codec.unhex("80 12 00 00 80" + " FF".repeat(128)));
        assertSw(0x6700, Codec.unhex("80 12 00 00 85" + " FF".repeat(133)));
        assertEquals(CardStatus.STEP_INIT, status().steps());
    }

    /** Quét toàn bộ 256 mã INS trên thẻ trắng và thẻ đã phát hành: không được có lỗi 6F00. */
    @Test
    public void quetMoiMaLenh() {
        for (int round = 0; round < 2; round++) {
            for (int ins = 0; ins < 256; ins++) {
                if (ins == 0x11 || ins == 0x12) {
                    continue;
                }
                for (String tail : new String[] {"", " 00", " 01 00", " FF" + " 00".repeat(255)}) {
                    int sw = send(Codec.unhex(String.format("80 %02X 00 00", ins) + tail));
                    assertTrue(String.format("INS %02X trả %04X", ins, sw), sw != 0x6F00);
                }
            }
            if (round == 0) {
                assertEquals(CardState.BLANK, status().state());
                issue();
            }
        }
        assertEquals(CardState.ACTIVE, status().state());
    }

    // ---- Môi trường ----

    /**
     * JCIDE thường nối kiểu T=0, thẻ JCOP thật thường nối kiểu T=1. jCardSim luôn đưa cả gói một lần,
     * nên vòng lặp nhận từng mảnh trong receive() phải thử trên cref hoặc JCIDE.
     */
    @Test
    public void chayDuocVoiCaHaiGiaoThuc() {
        for (String protocol : new String[] {"T=0", "T=1"}) {
            insertBlankCard();
            chip.changeProtocol(protocol);
            assertSw(0x9000, Commands.select());
            issue();
            assertEquals(protocol, CardState.ACTIVE, status().state());
        }
    }

    @Test
    public void ramDuocXoaSauKhiDatPin() throws Exception {
        assertSw(0x9000, init());
        byte[] ram = inside("ram");
        assertTrue("PIN/PUK không còn trong RAM", Codec.hex(ram).replaceAll("[ 0]", "").isEmpty());
    }
}
