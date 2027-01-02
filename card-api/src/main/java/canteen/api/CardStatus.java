package canteen.api;

import java.util.Arrays;

/** Phản hồi 17 byte của GET_STATUS. */
public record CardStatus(int version, CardState state, int steps, int pinTries, int pukTries,
                         int counter, int photoLength, String cardId) {

    public static final int LENGTH = 17;
    public static final int STEP_INIT = 0x01;
    public static final int STEP_SCHOOL_KEY = 0x02;
    public static final int STEP_PROFILE = 0x04;

    public static CardStatus parse(byte[] d) {
        if (d.length != LENGTH) {
            throw new IllegalArgumentException("GET_STATUS phải trả " + LENGTH + " byte, nhận " + d.length);
        }
        return new CardStatus(d[0] & 0xFF, CardState.of(d[1]), d[2] & 0xFF, d[3], d[4],
                Codec.u2(d, 5), Codec.u2(d, 7),
                Codec.hex(Arrays.copyOfRange(d, 9, LENGTH)).replace(" ", ""));
    }

    /** Mã thẻ dạng số, như in trên màn hình và lưu trong CSDL. */
    public long number() {
        return Long.parseUnsignedLong(cardId, 16);
    }

    public boolean hasStep(int step) {
        return (steps & step) == step;
    }

    @Override
    public String toString() {
        return state.label() + " | mã thẻ " + cardId + " | PIN còn " + pinTries + " lượt, PUK còn " + pukTries
                + " lượt | counter " + counter + " | bước phát hành " + String.format("%02X", steps);
    }
}
