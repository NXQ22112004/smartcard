package canteen.link;

import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.Signature;

/** Trường ký lên một dãy byte. Khóa riêng không rời nơi cất nó, chỉ có chữ ký đi ra. */
@FunctionalInterface
public interface SchoolSigner {

    byte[] sign(byte[] message);

    static SchoolSigner with(PrivateKey key) {
        return message -> {
            try {
                Signature signature = Signature.getInstance("SHA1withRSA");
                signature.initSign(key);
                signature.update(message);
                return signature.sign();
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException("Không ký được bằng khóa của trường", e);
            }
        };
    }
}
