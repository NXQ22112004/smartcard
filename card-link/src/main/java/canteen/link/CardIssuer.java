package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.api.SignedMessages;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Arrays;

/** Phát hành và vô hiệu hóa thẻ (mảng 1, phía máy tính). */
public final class CardIssuer {

    private final CardSession session;

    public CardIssuer(CardSession session) {
        this.session = session;
    }

    /**
     * Phát hành thẻ trắng, trả về khóa công khai của thẻ để lưu vào CSDL.
     * Lần trước bị ngắt giữa chừng thì cứ gọi lại: thẻ làm lại từ bước đầu.
     *
     * @param photo ảnh JPEG tối đa 8192 byte, mảng rỗng nếu không có ảnh
     */
    public RSAPublicKey issue(byte[] cardId, char[] pin, char[] puk, RSAPublicKey schoolKey,
                              ProfileRecord profile, byte[] photo) throws CardOpException {
        profile.toBytes();   // dữ liệu sai thì báo ngay, trước khi động vào thẻ
        if (photo.length > Commands.PHOTO_MAX) {
            throw new IllegalArgumentException("Ảnh dài " + photo.length + " byte, tối đa " + Commands.PHOTO_MAX);
        }
        return session.exclusive(() -> {
            if (session.status().state() != CardState.BLANK) {
                throw new CardOpException(Kind.WRONG_STATE, "Thẻ này đã phát hành, hãy dùng thẻ trắng");
            }
            session.send(Commands.issueInit(cardId, pin, puk));
            session.send(Commands.setSchoolKey(schoolKey));
            RSAPublicKey cardKey = readPublicKey();
            new ProfileService(session).write(profile, photo);
            session.send(Commands.issueFinish());
            return cardKey;
        });
    }

    public RSAPublicKey readPublicKey() throws CardOpException {
        byte[] data = session.send(Commands.getPublicKey());
        if (data.length <= Commands.RSA_LEN) {
            throw new CardOpException(Kind.INCOMPATIBLE, "Khóa công khai của thẻ quá ngắn");
        }
        BigInteger modulus = new BigInteger(1, Arrays.copyOf(data, Commands.RSA_LEN));
        BigInteger exponent = new BigInteger(1, Arrays.copyOfRange(data, Commands.RSA_LEN, data.length));
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(modulus, exponent));
        } catch (GeneralSecurityException e) {
            throw new CardOpException(Kind.OTHER, "Khóa công khai của thẻ không hợp lệ", e);
        }
    }

    /** Vô hiệu hóa vĩnh viễn; thẻ chỉ nghe khi có chữ ký của trường. */
    public void terminate(PrivateKey schoolKey) throws CardOpException {
        session.exclusive(() -> {
            CardStatus status = session.status();
            byte[] message = SignedMessages.terminate(Codec.unhex(status.cardId()), status.counter());
            return session.send(Commands.terminate(sign(schoolKey, message)));
        });
    }

    private static byte[] sign(PrivateKey key, byte[] message) throws CardOpException {
        try {
            Signature signature = Signature.getInstance("SHA1withRSA");
            signature.initSign(key);
            signature.update(message);
            return signature.sign();
        } catch (GeneralSecurityException e) {
            throw new CardOpException(Kind.OTHER, "Không ký được bằng khóa của trường", e);
        }
    }
}
