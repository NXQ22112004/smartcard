package canteen.api;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Một dòng lịch sử ghi trên thẻ. */
public record WalletEntry(boolean topUp, int amount, int balance, int counter, LocalDate day) {

    public static final int LENGTH = 16;

    /** Phản hồi của GET_HISTORY, mới nhất đứng trước. */
    public static List<WalletEntry> parse(byte[] d) {
        if (d.length % LENGTH != 0) {
            throw new IllegalArgumentException("GET_HISTORY phải trả bội số của " + LENGTH + " byte, nhận " + d.length);
        }
        List<WalletEntry> entries = new ArrayList<>();
        for (int at = 0; at < d.length; at += LENGTH) {
            if (d[at] != 'T' && d[at] != 'P') {
                throw new IllegalArgumentException("Loại giao dịch lạ trong lịch sử: " + d[at]);
            }
            entries.add(new WalletEntry(d[at] == 'T', Codec.u2(d, at + 1), Codec.u2(d, at + 3), Codec.u2(d, at + 5),
                    Codec.fromDays(Codec.u2(d, at + 7))));
        }
        return entries;
    }
}
