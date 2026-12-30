package canteen.link;

import canteen.api.CardOpException;
import canteen.api.Commands;
import java.util.Arrays;

/**
 * PIN và PUK (mảng 2, phía máy tính). Mọi mảng PIN/PUK truyền vào đều bị xóa sau khi dùng.
 * Sai mã: {@link CardOpException} loại WRONG_PIN, số lần còn lại ở {@code triesLeft()}.
 */
public final class PinService {

    private final CardSession session;

    public PinService(CardSession session) {
        this.session = session;
    }

    /** Mở phiên PIN, có hiệu lực đến khi rút thẻ hoặc {@link #logout()}. */
    public void verify(char[] pin) throws CardOpException {
        try {
            session.send(Commands.verifyPin(pin));
        } finally {
            wipe(pin);
        }
    }

    /** Đổi PIN. Xong thì phiên PIN đóng lại, phải nhập PIN mới. */
    public void change(char[] oldPin, char[] newPin) throws CardOpException {
        try {
            if (Arrays.equals(oldPin, newPin)) {
                throw new IllegalArgumentException("PIN mới phải khác PIN cũ");
            }
            session.send(Commands.changePin(oldPin, newPin));
        } finally {
            wipe(oldPin, newPin);
        }
    }

    /** Mở khóa bằng PUK và đặt PIN mới. Sai PUK 5 lần thì thẻ vô hiệu vĩnh viễn. */
    public void unblock(char[] puk, char[] newPin) throws CardOpException {
        try {
            session.send(Commands.unblockPin(puk, newPin));
        } finally {
            wipe(puk, newPin);
        }
    }

    public void logout() throws CardOpException {
        session.send(Commands.logout());
    }

    static void wipe(char[]... secrets) {
        for (char[] secret : secrets) {
            Arrays.fill(secret, '0');
        }
    }
}
