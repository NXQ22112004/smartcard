package canteen;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.Test;

/** Đợt 2: dữ liệu trong EEPROM đã mã hóa, khóa chỉ mở được bằng PIN hoặc PUK. */
public class EncryptionTest extends AppletTestBase {

    private static final byte[] PHOTO = photo(500);

    private void issueWithPhoto() {
        assertSw(0x9000, init());
        assertSw(0x9000, schoolKey());
        assertSw(0x9000, Commands.writeProfile(AN));
        writePhoto(PHOTO);
        assertSw(0x9000, Commands.issueFinish());
    }

    private String eeprom(String field) throws Exception {
        return Codec.hex(this.<byte[]>inside(field));
    }

    private byte[] rawPhotoBlock(int block) {
        assertSw(0x9000, Commands.readRawPhotoBlock(block));
        return data;
    }

    /** Tính lại toàn bộ bằng thư viện của Java, không dùng code của applet: đúng SHA-256, AES-ECB, AES-CBC. */
    private static byte[] aes(String mode, int op, byte[] key, byte[] iv, byte[] input) throws Exception {
        Cipher c = Cipher.getInstance("AES/" + mode + "/NoPadding");
        SecretKeySpec k = new SecretKeySpec(key, "AES");
        if (iv == null) {
            c.init(op, k);
        } else {
            c.init(op, k, new IvParameterSpec(iv));
        }
        return c.doFinal(input);
    }

    private byte[] unwrap(String secret, String salt, String wrap) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        sha.update(this.<byte[]>inside(salt));
        byte[] kek = Arrays.copyOf(sha.digest(secret.getBytes(StandardCharsets.US_ASCII)), 16);
        return aes("ECB", Cipher.DECRYPT_MODE, kek, null, inside(wrap));
    }

    @Test
    public void mayTinhTinhLaiRaDungHoSo() throws Exception {
        issueWithPhoto();
        byte[] dek = unwrap("123456", "pinSalt", "pinWrap");
        assertArrayEquals("bản bọc bằng PUK mở ra cùng một khóa", dek, unwrap("87654321", "pukSalt", "pukWrap"));
        byte[] stored = inside("profile");
        byte[] plain = aes("CBC", Cipher.DECRYPT_MODE, dek, Arrays.copyOf(stored, 16),
                Arrays.copyOfRange(stored, 16, 128));
        assertEquals(AN, ProfileRecord.parse(plain));

        byte[] iv = this.<byte[]>inside("photoIv").clone();
        iv[15] ^= 1;   // khối số 1
        byte[] block = aes("CBC", Cipher.DECRYPT_MODE, dek, iv, rawPhotoBlock(1));
        assertArrayEquals(Arrays.copyOfRange(PHOTO, 240, 480), block);
    }

    @Test
    public void eepromKhongConChuNaoDocDuoc() throws Exception {
        issueWithPhoto();
        String profile = eeprom("profile");
        for (int at = 0; at < 112; at += 16) {
            String plain = Codec.hex(Arrays.copyOfRange(AN.toBytes(), at, at + 16));
            assertFalse("khối " + at / 16 + " còn nguyên bản rõ", profile.contains(plain));
        }
        String photo = eeprom("photo");
        for (int at = 0; at + 16 <= PHOTO.length; at += 16) {
            assertFalse(photo.contains(Codec.hex(Arrays.copyOfRange(PHOTO, at, at + 16))));
        }
    }

    @Test
    public void cungNoiDungMaHoaRaKhacNhau() throws Exception {
        issueWithPhoto();
        String first = eeprom("profile");
        String firstPhoto = eeprom("photo");
        insertBlankCard();
        issueWithPhoto();
        assertFalse("hai thẻ hai khóa", first.equals(eeprom("profile")));
        assertFalse(firstPhoto.equals(eeprom("photo")));

        // Ảnh toàn một màu: khối nào cũng giống nhau nhưng mã hóa xong phải khác nhau
        insertBlankCard();
        assertSw(0x9000, init());
        writePhoto(new byte[480]);
        byte[] stored = inside("photo");
        assertFalse(Arrays.equals(Arrays.copyOf(stored, 240), Arrays.copyOfRange(stored, 240, 480)));
        assertFalse(Arrays.equals(Arrays.copyOf(stored, 16), Arrays.copyOfRange(stored, 16, 32)));
    }

    @Test
    public void docThoKhongCanPinNhungChiThayBanMaHoa() throws Exception {
        assertSw("thẻ trắng", 0x6985, Commands.readRawProfile());
        issueWithPhoto();
        powerCycle();
        assertSw(0x9000, Commands.readRawProfile());
        assertEquals(eeprom("profile"), Codec.hex(data));
        assertEquals(240, rawPhotoBlock(0).length);
        assertEquals("500 = 2 × 240 + 20, làm tròn lên bội 16", 32, rawPhotoBlock(2).length);
        assertSw(0x6A86, Commands.readRawPhotoBlock(3));
        assertSw(0x6A86, Codec.unhex("80 F1 01 01 00"));
        assertSw(0x6A86, Codec.unhex("80 F1 03 01 00"));
        for (int p1 = 0; p1 < 256; p1++) {
            if (p1 < 1 || p1 > 3) {
                assertSw(0x6A86, Codec.unhex(String.format("80 F1 %02X 00 00", p1)));
            }
        }
    }

    @Test
    public void doiPinChiBocLaiKhoa() throws Exception {
        issueWithPhoto();
        String profile = eeprom("profile");
        String salt = eeprom("pinSalt");
        String wrap = eeprom("pinWrap");
        String pukWrap = eeprom("pukWrap");
        assertSw(0x9000, Commands.changePin("123456".toCharArray(), "654321".toCharArray()));
        assertEquals("hồ sơ không phải mã hóa lại", profile, eeprom("profile"));
        assertEquals("bản bọc bằng PUK không đổi", pukWrap, eeprom("pukWrap"));
        assertFalse(salt.equals(eeprom("pinSalt")));
        assertFalse(wrap.equals(eeprom("pinWrap")));
        powerCycle();
        assertSw(0x9000, verify("654321"));
        assertHolderReadable();
    }

    @Test
    public void moKhoaBangPukVanDocDuocDuLieu() {
        issueWithPhoto();
        for (int i = 0; i < 3; i++) {
            send(verify("000000"));
        }
        powerCycle();
        assertSw(0x9000, Commands.unblockPin("87654321".toCharArray(), "111111".toCharArray()));
        assertSw(0x9000, verify("111111"));
        assertHolderReadable();
        assertSw(0x9000, Commands.changePin("111111".toCharArray(), "222222".toCharArray()));
        assertSw("PUK dùng lại được nhiều lần", 0x9000,
                Commands.unblockPin("87654321".toCharArray(), "333333".toCharArray()));
        assertSw(0x9000, verify("333333"));
        assertHolderReadable();
    }

    private void assertHolderReadable() {
        assertSw(0x9000, Commands.readProfile());
        assertEquals(AN, ProfileRecord.parse(data));
        assertArrayEquals(PHOTO, readPhoto(PHOTO.length));
    }

    /** Khóa bản rõ chỉ được ở trong RAM lúc phiên PIN đang mở. */
    @Test
    public void dongPhienLaMatKhoaTrongRam() throws Exception {
        boolean[] ready = inside("dekReady");
        assertFalse(ready[0]);
        issueWithPhoto();
        assertFalse("phát hành xong không để lại khóa", ready[0]);
        Command[] closers = {Commands.logout(), verify("000000"), Commands.select(),
            Commands.changePin("000000".toCharArray(), "111111".toCharArray()),
            Commands.unblockPin("00000000".toCharArray(), "111111".toCharArray()),
            Commands.changePin("123456".toCharArray(), "123457".toCharArray())};
        for (Command c : closers) {
            assertSw(0x9000, verify("123456"));
            assertEquals(true, ready[0]);
            send(c);
            assertFalse(c.name(), ready[0]);
            assertSw(0x6982, Commands.readProfile());
        }
    }

    @Test
    public void ramKhongConKhoaVaDuLieuRo() throws Exception {
        issueWithPhoto();
        byte[] ram = inside("ram");
        String dek = Codec.hex(unwrap("123456", "pinSalt", "pinWrap"));
        assertSw(0x9000, verify("123456"));
        assertFalse(Codec.hex(ram).contains(dek));
        for (Command c : new Command[] {Commands.readProfile(), Commands.readPhotoBlock(0),
                Commands.setPhone("0355998877")}) {
            assertSw(0x9000, c);
            assertEquals(c.name(), " 00".repeat(256).trim(), Codec.hex(ram));
        }
    }
}
