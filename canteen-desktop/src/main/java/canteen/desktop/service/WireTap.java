package canteen.desktop.service;

import canteen.api.Codec;
import canteen.link.ApduLog;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chỉ để demo: đóng vai kẻ nghe lén đường truyền, giữ lại lệnh nạp tiền gần nhất mà thẻ đã nhận. */
public final class WireTap {

    private static final Pattern TOPUP = Pattern.compile(">> (80 41 [0-9A-F ]+?) +TOPUP");
    private static final Pattern ACCEPTED = Pattern.compile("<< ([0-9A-F]{2} )*90 00 .*");

    private byte[] waiting;
    private byte[] captured;

    public WireTap(ApduLog log) {
        log.addListener(this::hear);
    }

    private synchronized void hear(String line) {
        Matcher topUp = TOPUP.matcher(line);
        if (topUp.matches()) {
            waiting = Codec.unhex(topUp.group(1));
        } else if (line.startsWith("<<")) {
            if (waiting != null && ACCEPTED.matcher(line).matches()) {
                captured = waiting;
            }
            waiting = null;
        }
    }

    /** Null nếu từ lúc mở phần mềm chưa có lần nạp nào thành công. */
    public synchronized byte[] lastTopUp() {
        return captured;
    }
}
