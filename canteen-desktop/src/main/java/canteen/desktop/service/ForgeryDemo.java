package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Codec;
import canteen.api.ProfileRecord;
import canteen.link.CardIssuer;
import canteen.link.CardSession;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;

/**
 * Chỉ để demo: làm một thẻ giả giống cách kẻ gian làm được. Mã thẻ đọc từ thẻ thật không cần PIN nên chép được;
 * khóa riêng nằm trong chip thẻ thật, không lệnh nào trả ra, nên thẻ giả phải dùng khóa của nó.
 */
public final class ForgeryDemo {

    /** PIN của thẻ giả, kẻ gian tự đặt. */
    public static final String PIN = "123456";

    private ForgeryDemo() { }

    public static void write(CardSession blankCard, String cardIdHex) throws CardOpException {
        ProfileRecord fake = new ProfileRecord("CT070244", "Kẻ Mạo Danh", LocalDate.of(2000, 1, 1), "CT7B", "CNTT",
                "0900000000", ProfileRecord.Type.STUDENT, LocalDate.now().plusYears(4));
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(1024);
            RSAPublicKey notSchool = (RSAPublicKey) generator.generateKeyPair().getPublic();
            new CardIssuer(blankCard).issue(Codec.unhex(cardIdHex), PIN.toCharArray(), "00000000".toCharArray(),
                    notSchool, fake, new byte[0], key -> { });
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // mọi JDK đều có RSA
        }
    }
}
