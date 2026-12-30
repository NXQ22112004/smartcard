package canteen.api;

/**
 * Dãy byte đem ký. Hai bên phải ghép giống hệt nhau, sai một byte là chữ ký không khớp.
 * Byte đầu là nhãn: chữ ký của lệnh này không dùng lại được cho lệnh khác.
 */
public final class SignedMessages {

    private SignedMessages() { }

    // ---- Trường ký, thẻ kiểm ----

    public static byte[] terminate(byte[] cardId, int counter) {
        return Codec.concat(tag('X'), cardId, Codec.u2(counter));
    }

    public static byte[] topUp(byte[] cardId, int amountK, int day, int counter) {
        return Codec.concat(tag('N'), cardId, Codec.amount(amountK), Codec.u2(day), Codec.u2(counter));
    }

    public static byte[] raiseLimit(byte[] cardId, int limitK, int counter) {
        return Codec.concat(tag('L'), cardId, Codec.u2(limitK), Codec.u2(counter));
    }

    public static byte[] updateProfile(byte[] cardId, int counter, ProfileRecord profile) {
        return Codec.concat(tag('H'), cardId, Codec.u2(counter), profile.toBytes());
    }

    // ---- Thẻ ký, phần mềm kiểm ----

    public static byte[] cardAuth(byte[] cardId, byte[] challenge) {
        return Codec.concat(tag('A'), cardId, challenge);
    }

    /** Biên nhận: {@code topUp} = nạp tiền ('T'), ngược lại là thanh toán ('P'). */
    public static byte[] receipt(boolean topUp, byte[] cardId, int amountK, int balanceK, int counter,
                                 int day, byte[] nonce) {
        return Codec.concat(tag(topUp ? 'T' : 'P'), cardId, Codec.amount(amountK), Codec.u2(balanceK),
                Codec.u2(counter), Codec.u2(day), nonce);
    }

    private static byte[] tag(char c) {
        return new byte[] {(byte) c};
    }
}
