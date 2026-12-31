package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.HostFrame;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

/**
 * Đầu đọc ảo nối tới card-host. Ngoài việc đọc thẻ còn có "khay thẻ ảo":
 * tạo thẻ mới, chọn thẻ nào cắm vào đầu đọc, rút ra.
 */
public final class SimCardService implements CardService {

    /** Một thẻ trong khay; {@code inUse}: đang cắm ở một đầu đọc nào đó. */
    public record TrayCard(String name, boolean inUse) { }

    private static final int CONNECT_TIMEOUT_MS = 2000;
    /** Đủ dài cho việc sinh khóa RSA lúc phát hành. */
    private static final int READ_TIMEOUT_MS = 30000;

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private volatile int pullAfter = -1;

    public SimCardService(int port) throws CardOpException {
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        } catch (IOException e) {
            throw new CardOpException(Kind.DISCONNECTED,
                    "Không nối được card-host ở cổng " + port + ". Hãy chạy card-host trước.", e);
        }
    }

    public List<TrayCard> cards() throws CardOpException {
        return call(HostFrame.text(HostFrame.OP_LIST, ""), Kind.OTHER).text().lines().map(line -> {
            int bar = line.indexOf('|');
            return new TrayCard(line.substring(0, bar), line.endsWith("|1"));
        }).toList();
    }

    public void createCard(String cardName) throws CardOpException {
        call(HostFrame.text(HostFrame.OP_NEW, cardName), Kind.OTHER);
    }

    public void insert(String cardName) throws CardOpException {
        call(HostFrame.text(HostFrame.OP_INSERT, cardName), Kind.OTHER);
    }

    public void eject() throws CardOpException {
        call(HostFrame.text(HostFrame.OP_EJECT, ""), Kind.OTHER);
    }

    @Override
    public String name() {
        return "Đầu đọc thẻ ảo (card-host)";
    }

    @Override
    public boolean isCardPresent() throws CardOpException {
        return call(HostFrame.text(HostFrame.OP_PRESENT, ""), Kind.OTHER).body()[0] == 1;
    }

    @Override
    public void connect() throws CardOpException {
        call(HostFrame.text(HostFrame.OP_RESET, ""), Kind.DISCONNECTED);
    }

    @Override
    public byte[] transmit(byte[] apdu) throws CardOpException {
        byte[] reply = call(new HostFrame(HostFrame.OP_APDU, apdu), Kind.DISCONNECTED).body();
        if ((apdu[1] & 0xFF) == pullAfter) {
            pullAfter = -1;
            eject();
            throw new CardOpException(Kind.DISCONNECTED, "Thẻ bị rút ra trước khi kịp trả lời");
        }
        return reply;
    }

    /**
     * Chỉ để demo và kiểm thử lúc xui nhất: lệnh kế tiếp có mã {@code ins} chạy xong trên thẻ,
     * nhưng thẻ bị giật ra trước khi phần mềm nhận được câu trả lời.
     */
    public void pullCardAfter(int ins) {
        pullAfter = ins;
    }

    @Override
    public void disconnect() {
        try {
            if (isCardPresent()) {
                connect();
            }
        } catch (CardOpException e) {
            // Mất card-host: thẻ ảo cũng đã mất nguồn
        }
    }

    /** Trả thẻ về khay rồi mới ngắt, để lần mở sau cắm lại được ngay. */
    @Override
    public void close() {
        if (!socket.isClosed()) {
            try {
                eject();
            } catch (CardOpException e) {
                // Mất card-host: không còn thẻ nào để trả
            }
        }
        closeSocket();
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            // Đằng nào cũng đang bỏ kết nối này
        }
    }

    /** {@code refused}: loại lỗi khi card-host trả lời nhưng từ chối thao tác. */
    private synchronized HostFrame call(HostFrame request, Kind refused) throws CardOpException {
        HostFrame reply;
        try {
            request.writeTo(out);
            reply = HostFrame.readFrom(in);
        } catch (IOException e) {
            closeSocket();   // khung tin có thể đang dở dang, dùng tiếp sẽ đọc lệch
            throw new CardOpException(Kind.DISCONNECTED, "Mất kết nối với card-host", e);
        }
        if (reply.code() != HostFrame.OK) {
            throw new CardOpException(refused, reply.text());
        }
        return reply;
    }
}
