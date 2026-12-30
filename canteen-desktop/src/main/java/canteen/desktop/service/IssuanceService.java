package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.link.CardIssuer;
import canteen.link.CardSession;
import java.nio.ByteBuffer;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

/** Phát hành thẻ: cấp mã thẻ, sinh PUK rồi ghi thẻ. */
public final class IssuanceService {

    /** {@code puk}: chỉ có ở đây, thẻ không bao giờ trả ra. */
    public record IssuedCard(String cardId, String puk, RSAPublicKey cardKey) { }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SecureRandom random = new SecureRandom();
    /** Đợt 1 chưa dùng tới chữ ký của trường nên khóa sinh mới mỗi lần chạy; đợt 2 nạp từ keystore. */
    private final KeyPair schoolKeys;

    public IssuanceService() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(1024);
            schoolKeys = generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // mọi JDK đều có RSA
        }
    }

    public IssuedCard issue(CardSession session, ProfileRecord profile, byte[] photo, char[] pin)
            throws CardOpException {
        long id = nextCardId(LocalDateTime.now());
        char[] puk = randomDigits(Commands.PUK_LEN);
        try {
            RSAPublicKey key = new CardIssuer(session).issue(ByteBuffer.allocate(Commands.CARD_ID_LEN).putLong(id).array(),
                    pin, puk, (RSAPublicKey) schoolKeys.getPublic(), profile, photo);
            return new IssuedCard(Long.toString(id), new String(puk), key);
        } finally {
            Arrays.fill(pin, '0');
            Arrays.fill(puk, '0');
        }
    }

    /** Mã thẻ = giờ phát hành đến giây + 3 số ngẫu nhiên. Đợt 2 có CSDL thì để CSDL cấp. */
    long nextCardId(LocalDateTime now) {
        return Long.parseLong(now.format(STAMP)) * 1000 + random.nextInt(1000);
    }

    private char[] randomDigits(int length) {
        char[] digits = new char[length];
        for (int i = 0; i < length; i++) {
            digits[i] = (char) ('0' + random.nextInt(10));
        }
        return digits;
    }
}
