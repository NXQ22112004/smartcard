package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.Receipt;
import canteen.api.SignedMessages;
import canteen.api.WalletEntry;
import canteen.api.WalletState;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

/** Ví tiền trên thẻ (mảng 5, phía máy tính). Lệnh nào cũng phải nhập PIN trước. */
public final class WalletService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CardSession session;

    public WalletService(CardSession session) {
        this.session = session;
    }

    public WalletState state() throws CardOpException {
        return parsed(Commands.getBalance(), WalletState::parse);
    }

    /** Tối đa 10 giao dịch gần nhất, mới nhất đứng trước. */
    public List<WalletEntry> history() throws CardOpException {
        return parsed(Commands.getHistory(), WalletEntry::parse);
    }

    /**
     * Trừ tiền. Xong thì thẻ tự đóng phiên PIN.
     *
     * @param cardId  mã thẻ trong sổ
     * @param cardKey khóa công khai trong sổ, để kiểm chữ ký trên biên nhận
     */
    public Receipt pay(byte[] cardId, PublicKey cardKey, int amountK, LocalDate day) throws CardOpException {
        byte[] nonce = nonce();
        return receipt(false, cardId, cardKey, amountK, day, nonce,
                session.send(Commands.pay(amountK, Codec.toDays(day), nonce)));
    }

    /** Nạp tiền bằng lệnh trường ký cho đúng thẻ này, đúng counter {@code counter}. Xong thì thẻ tự đóng phiên PIN. */
    public Receipt topUp(byte[] cardId, PublicKey cardKey, int amountK, LocalDate day, int counter,
                         SchoolSigner school) throws CardOpException {
        byte[] nonce = nonce();
        int days = Codec.toDays(day);
        byte[] order = school.sign(SignedMessages.topUp(cardId, amountK, days, counter));
        return receipt(true, cardId, cardKey, amountK, day, nonce,
                session.send(Commands.topUp(amountK, days, counter, nonce, order)));
    }

    /** Chủ thẻ tự hạ hạn mức; đòi nâng thì thẻ từ chối vì thiếu chữ ký của trường. */
    public void lowerLimit(int limitK) throws CardOpException {
        session.send(Commands.setLimit(limitK));
    }

    /** Trường đặt hạn mức bất kỳ. Thẻ tính lại số đã chi hôm nay từ 0. */
    public void setLimit(byte[] cardId, int limitK, int counter, SchoolSigner school) throws CardOpException {
        session.send(Commands.setLimit(limitK, school.sign(SignedMessages.raiseLimit(cardId, limitK, counter))));
    }

    private static Receipt receipt(boolean topUp, byte[] cardId, PublicKey cardKey, int amountK, LocalDate day,
                                   byte[] nonce, byte[] reply) throws CardOpException {
        Receipt receipt;
        try {
            receipt = Receipt.parse(topUp, amountK, day, nonce, reply);
        } catch (IllegalArgumentException e) {
            throw new CardOpException(Kind.INCOMPATIBLE, e.getMessage(), e);
        }
        if (!CardAuthenticator.signed(cardKey, receipt.signedBytes(cardId), receipt.signature())) {
            throw new CardOpException(Kind.NOT_TRUSTED, "Biên nhận không đúng chữ ký của thẻ. Giữ thẻ lại và đối soát.");
        }
        return receipt;
    }

    private <T> T parsed(Command command, Function<byte[], T> parser) throws CardOpException {
        byte[] data = session.send(command);
        try {
            return parser.apply(data);
        } catch (IllegalArgumentException e) {
            throw new CardOpException(Kind.INCOMPATIBLE, "Thẻ trả dữ liệu ví không đúng bảng lệnh", e);
        }
    }

    private static byte[] nonce() {
        byte[] nonce = new byte[Commands.NONCE_LEN];
        RANDOM.nextBytes(nonce);
        return nonce;
    }
}
