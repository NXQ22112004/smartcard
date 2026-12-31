package canteen.link;

import canteen.api.CardOpException;
import canteen.api.Commands;
import canteen.api.SignedMessages;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.SignatureException;

/**
 * Hỏi - đáp bằng RSA: phần mềm gửi số ngẫu nhiên, thẻ ký, phần mềm kiểm bằng khóa công khai đã lưu.
 * Chép được mã thẻ và hồ sơ cũng không chép được khóa riêng, nên thẻ giả ký sai.
 */
public final class CardAuthenticator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private CardAuthenticator() { }

    /**
     * @param cardId     mã thẻ trong sổ
     * @param registered khóa công khai lưu trong sổ lúc phát hành, không phải khóa đọc từ chính thẻ đang kiểm
     */
    public static boolean holdsKey(CardSession session, byte[] cardId, PublicKey registered) throws CardOpException {
        byte[] challenge = new byte[16];
        RANDOM.nextBytes(challenge);   // mỗi lần một số mới: ghi lại câu trả lời cũ cũng vô ích
        byte[] answer = session.send(Commands.internalAuth(challenge));
        return signed(registered, SignedMessages.cardAuth(cardId, challenge), answer);
    }

    /** Chữ ký này có phải của thẻ giữ khóa riêng tương ứng không. */
    public static boolean signed(PublicKey key, byte[] message, byte[] signature) {
        try {
            Signature check = Signature.getInstance("SHA1withRSA");
            check.initVerify(key);
            check.update(message);
            return check.verify(signature);
        } catch (SignatureException | InvalidKeyException e) {
            return false;   // chữ ký sai độ dài, sai định dạng
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // mọi JDK đều có RSA
        }
    }
}
