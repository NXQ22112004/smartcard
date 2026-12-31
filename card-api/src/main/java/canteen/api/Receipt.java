package canteen.api;

import java.time.LocalDate;
import java.util.Arrays;

/**
 * Biên nhận của TOPUP hoặc PAY. Thẻ chỉ trả số dư, counter và chữ ký; các phần còn lại là thứ phần mềm đã gửi đi.
 * Ghép lại rồi kiểm chữ ký nên thẻ không thể trừ một số tiền khác mà chữ ký vẫn khớp.
 */
public record Receipt(boolean topUp, int amount, int balance, int counter, LocalDate day, byte[] nonce,
                      byte[] signature) {

    public static final int LENGTH = 4 + Commands.RSA_LEN;

    public static Receipt parse(boolean topUp, int amount, LocalDate day, byte[] nonce, byte[] reply) {
        if (reply.length != LENGTH) {
            throw new IllegalArgumentException("Biên nhận phải dài " + LENGTH + " byte, nhận " + reply.length);
        }
        return new Receipt(topUp, amount, Codec.u2(reply, 0), Codec.u2(reply, 2), day, nonce,
                Arrays.copyOfRange(reply, 4, LENGTH));
    }

    /** Dãy byte mà thẻ đã ký. */
    public byte[] signedBytes(byte[] cardId) {
        return SignedMessages.receipt(topUp, cardId, amount, balance, counter, Codec.toDays(day), nonce);
    }
}
