package canteen.api;

import java.time.LocalDate;

/** Phản hồi 10 byte của GET_BALANCE. Mọi số tiền tính bằng nghìn đồng. */
public record WalletState(int balance, int spent, int limit, LocalDate lastDay, int counter) {

    public static final int LENGTH = 10;
    public static final int MAX = 5000;

    public static WalletState parse(byte[] d) {
        if (d.length != LENGTH) {
            throw new IllegalArgumentException("GET_BALANCE phải trả " + LENGTH + " byte, nhận " + d.length);
        }
        return new WalletState(Codec.u2(d, 0), Codec.u2(d, 2), Codec.u2(d, 4), Codec.fromDays(Codec.u2(d, 6)),
                Codec.u2(d, 8));
    }

    /** Thẻ chỉ đặt lại "đã chi" khi có giao dịch của ngày mới, nên sang ngày thì phải tự hiểu là 0. */
    public int spentOn(LocalDate today) {
        return today.isAfter(lastDay) ? 0 : spent;
    }

    /** Còn được trả tối đa bao nhiêu hôm nay: vừa trong số dư, vừa trong hạn mức. */
    public int payableOn(LocalDate today) {
        return Math.max(0, Math.min(balance, limit - spentOn(today)));
    }
}
