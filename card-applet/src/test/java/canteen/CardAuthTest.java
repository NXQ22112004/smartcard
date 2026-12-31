package canteen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import canteen.api.CardState;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.api.SignedMessages;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.LocalDate;
import java.util.Arrays;
import org.junit.Test;

/** Đợt 2: thẻ chứng minh mình là thẻ thật; trường sửa hồ sơ bằng chữ ký; chủ thẻ tự sửa số điện thoại. */
public class CardAuthTest extends AppletTestBase {

    private static final byte[] CHALLENGE = Codec.unhex("0F1E2D3C4B5A69788796A5B4C3D2E1F0");
    private static final ProfileRecord MOVED = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "AT19A", "ATTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.of(2029, 6, 30));

    private PublicKey cardKey() throws Exception {
        assertSw(0x9000, Commands.getPublicKey());
        return KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
                new BigInteger(1, Arrays.copyOf(data, 128)),
                new BigInteger(1, Arrays.copyOfRange(data, 128, data.length))));
    }

    private static boolean verifies(PublicKey key, byte[] message, byte[] signature) throws Exception {
        Signature s = Signature.getInstance("SHA1withRSA");
        s.initVerify(key);
        s.update(message);
        return s.verify(signature);
    }

    // ---- INTERNAL_AUTH ----

    @Test
    public void theThatTraLoiDung() throws Exception {
        issue();
        PublicKey key = cardKey();
        assertSw(0x9000, Commands.internalAuth(CHALLENGE));
        byte[] signature = data;
        assertEquals(128, signature.length);
        assertTrue(verifies(key, SignedMessages.cardAuth(ID, CHALLENGE), signature));
        assertFalse("câu trả lời cũ không dùng cho câu hỏi mới",
                verifies(key, SignedMessages.cardAuth(ID, new byte[16]), signature));
        assertFalse("thẻ khác mã", verifies(key, SignedMessages.cardAuth(new byte[8], CHALLENGE), signature));
    }

    @Test
    public void theSaoChepBiLo() throws Exception {
        issue();
        PublicKey registered = cardKey();
        insertBlankCard();
        issue();   // cùng mã thẻ, cùng hồ sơ, nhưng khóa riêng không chép được
        assertSw(0x9000, Commands.internalAuth(CHALLENGE));
        assertFalse(verifies(registered, SignedMessages.cardAuth(ID, CHALLENGE), data));
    }

    @Test
    public void hoiDuocKhiKhoaPinKhongHoiDuocTheTrangHoacVoHieu() throws Exception {
        assertSw(0x6985, Commands.internalAuth(CHALLENGE));
        assertSw(0x9000, init());
        assertSw("đang phát hành dở", 0x6985, Commands.internalAuth(CHALLENGE));
        issue();
        for (int i = 0; i < 3; i++) {
            send(verify("000000"));
        }
        assertEquals(CardState.PIN_BLOCKED, status().state());
        assertSw(0x9000, Commands.internalAuth(CHALLENGE));
        byte[] signature = data;
        assertTrue(verifies(cardKey(), SignedMessages.cardAuth(ID, CHALLENGE), signature));
        assertSw(0x9000, terminate(ID, 0));
        assertSw(0x6985, Commands.internalAuth(CHALLENGE));
    }

    @Test
    public void internalAuthSaiDinhDang() {
        issue();
        assertSw(0x6700, Codec.unhex("80 50 00 00 0F" + " 00".repeat(15) + " 00"));
        assertSw(0x6700, Codec.unhex("80 50 00 00 11" + " 00".repeat(17) + " 00"));
        assertSw(0x6A86, Codec.unhex("80 50 00 01 10" + " 00".repeat(16) + " 00"));
    }

    // ---- Trường sửa hồ sơ ----

    private static Command update(PrivateKey key, byte[] cardId, int counter, ProfileRecord profile) throws Exception {
        return Commands.writeProfile(profile, sign(key, SignedMessages.updateProfile(cardId, counter, profile)));
    }

    private void assertProfile(ProfileRecord expected) {
        assertSw(0x9000, Commands.readProfile());
        assertEquals(expected, ProfileRecord.parse(data));
    }

    @Test
    public void truongSuaHoSo() throws Exception {
        issue();
        Command signed = update(school.getPrivate(), ID, 0, MOVED);
        assertSw("chưa nhập PIN", 0x6982, signed);
        assertSw(0x9000, verify("123456"));
        assertSw(0x9000, signed);
        assertEquals("mỗi lần sửa dùng hết một số counter", 1, status().counter());
        assertProfile(MOVED);
        powerCycle();
        assertSw(0x9000, verify("123456"));
        assertProfile(MOVED);
    }

    @Test
    public void khongGuiLaiDuocLenhSuaCu() throws Exception {
        issue();
        assertSw(0x9000, verify("123456"));
        Command toMoved = update(school.getPrivate(), ID, 0, MOVED);
        assertSw(0x9000, toMoved);
        assertSw(0x9000, update(school.getPrivate(), ID, 1, AN));
        assertSw("ghi lại lệnh cũ rồi phát lại", 0x9404, toMoved);
        assertProfile(AN);
        assertEquals(2, status().counter());
    }

    @Test
    public void chuKyKhongKhopThiGiuNguyenHoSo() throws Exception {
        issue();
        assertSw(0x9000, verify("123456"));
        byte[] otherCard = Codec.unhex("00 00 00 00 00 00 03 EA");
        assertSw("chữ ký cho thẻ khác", 0x9404, update(school.getPrivate(), otherCard, 0, MOVED));
        assertSw("sai counter", 0x9404, update(school.getPrivate(), ID, 1, MOVED));
        assertSw("không phải trường ký", 0x9404, update(newKeys(1024).getPrivate(), ID, 0, MOVED));
        byte[] forged = update(school.getPrivate(), ID, 0, MOVED).toBytes();
        forged[5 + 74] ^= 1;   // đổi tên lớp sau khi trường đã ký
        assertSw(0x9404, forged);
        assertSw("nhãn 'X' không dùng thay 'H' được", 0x9404, Commands.writeProfile(MOVED,
                sign(school.getPrivate(), SignedMessages.terminate(ID, 0))));
        assertProfile(AN);
        assertEquals(0, status().counter());
        assertSw(0x6A86, Codec.unhex("80 30 01 01 F0" + " 00".repeat(240)));
        assertSw(0x6700, Codec.unhex("80 30 01 00 EF" + " 00".repeat(239)));
    }

    @Test
    public void suaHoSoXongVoHieuPhaiDungCounterMoi() throws Exception {
        issue();
        assertSw(0x9000, verify("123456"));
        assertSw(0x9000, update(school.getPrivate(), ID, 0, MOVED));
        assertSw(0x9404, terminate(ID, 0));
        assertSw(0x9000, terminate(ID, 1));
        assertSw(0x6985, update(school.getPrivate(), ID, 1, AN));
    }

    // ---- Chủ thẻ sửa số điện thoại ----

    @Test
    public void chuTheTuSuaSoDienThoai() throws Exception {
        issue();
        assertSw(0x6982, Commands.setPhone("0355998877"));
        assertSw(0x9000, verify("123456"));
        String before = Codec.hex(this.<byte[]>inside("profile"));
        assertSw(0x9000, Commands.setPhone("0355998877"));
        assertProfile(new ProfileRecord(AN.studentId(), AN.fullName(), AN.birthDate(), AN.className(),
                AN.faculty(), "0355998877", AN.type(), AN.expiry()));
        String after = Codec.hex(this.<byte[]>inside("profile"));
        assertFalse("IV mới thì khối đầu cũng khác, dù chỉ sửa số điện thoại",
                before.substring(0, 95).equals(after.substring(0, 95)));
        assertEquals("không dùng đến counter", 0, status().counter());
    }

    @Test
    public void soDienThoaiSaiDinhDang() {
        assertSw("thẻ trắng", 0x6985, Commands.setPhone("0355998877"));
        issue();
        assertSw(0x9000, verify("123456"));
        assertSw(0x6700, Codec.unhex("80 32 00 00 09 30 33 35 35 39 39 38 38 37"));
        assertSw(0x6A80, Codec.unhex("80 32 00 00 0A 30 33 35 35 39 39 38 38 37 41"));
        assertSw(0x6A86, Codec.unhex("80 32 01 00 0A 30 33 35 35 39 39 38 38 37 37"));
        assertProfile(AN);
    }
}
