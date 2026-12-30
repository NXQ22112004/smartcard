package canteen.host;

import canteen.api.HostFrame;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Tiến trình giữ các thẻ ảo. Tắt phần mềm bán hàng thì thẻ vẫn còn; tắt card-host mới mất thẻ.
 * Chỉ nghe trên máy này (loopback), không mở ra mạng.
 */
public final class CardHost implements AutoCloseable {

    private static final int MAX_CARDS = 100;
    private static final Pattern CARD_NAME = Pattern.compile("[A-Za-z0-9_-]{1,30}");

    private final ServerSocket server;
    private final Map<String, VirtualCard> tray = new TreeMap<>();
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final Thread acceptor;

    /** {@code port} = 0: tự chọn cổng trống (dùng khi kiểm thử). */
    public CardHost(int port) throws IOException {
        server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
        acceptor = new Thread(this::acceptLoop, "card-host");
        acceptor.start();
    }

    public int port() {
        return server.getLocalPort();
    }

    private void acceptLoop() {
        while (!server.isClosed()) {
            try {
                Socket client = server.accept();
                clients.add(client);
                Thread reader = new Thread(() -> serve(client), "reader-" + client.getPort());
                reader.setDaemon(true);
                reader.start();
            } catch (SocketException e) {
                return;   // close() vừa đóng cổng
            } catch (IOException e) {
                System.err.println("card-host: " + e.getMessage());
            }
        }
    }

    /** Mỗi kết nối là một đầu đọc ảo. Mất kết nối thì thẻ tự trả về khay. */
    private void serve(Socket client) {
        Reader reader = new Reader();
        try (client;
             DataInputStream in = new DataInputStream(client.getInputStream());
             DataOutputStream out = new DataOutputStream(new BufferedOutputStream(client.getOutputStream()))) {
            client.setTcpNoDelay(true);
            while (true) {
                reader.handle(HostFrame.readFrom(in)).writeTo(out);
            }
        } catch (IOException e) {
            // Phần mềm đã đóng kết nối
        } finally {
            reader.eject();
            clients.remove(client);
        }
    }

    /** Trả về khi cổng đã đóng hẳn: luồng đang đợi trong accept() còn giữ cổng mở thêm một chút. */
    @Override
    public void close() throws IOException {
        server.close();
        try {
            acceptor.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        for (Socket client : clients) {
            client.close();
        }
    }

    private String list() {
        synchronized (tray) {
            return tray.values().stream().map(c -> c.name() + "|" + (c.inUse() ? 1 : 0))
                    .collect(Collectors.joining("\n"));
        }
    }

    /** Thêm một thẻ trắng vào khay. */
    public void create(String name) {
        if (!CARD_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Tên thẻ chỉ gồm chữ không dấu, số, - và _, tối đa 30 ký tự");
        }
        synchronized (tray) {
            if (tray.containsKey(name)) {
                throw new IllegalArgumentException("Đã có thẻ tên " + name);
            }
            if (tray.size() >= MAX_CARDS) {
                throw new IllegalArgumentException("Khay đã đầy " + MAX_CARDS + " thẻ");
            }
            tray.put(name, new VirtualCard(name));
        }
    }

    private VirtualCard find(String name) {
        synchronized (tray) {
            VirtualCard card = tray.get(name);
            if (card == null) {
                throw new IllegalArgumentException("Không có thẻ tên " + name);
            }
            return card;
        }
    }

    /** Một đầu đọc ảo, chứa nhiều nhất một thẻ. */
    private final class Reader {

        private VirtualCard card;

        HostFrame handle(HostFrame request) {
            try {
                return new HostFrame(HostFrame.OK, run(request));
            } catch (IllegalArgumentException | IllegalStateException e) {
                return HostFrame.text(HostFrame.ERROR, e.getMessage());
            } catch (RuntimeException e) {
                return HostFrame.text(HostFrame.ERROR, "Lỗi trong thẻ ảo: " + e);
            }
        }

        private byte[] run(HostFrame request) {
            switch (request.code()) {
                case HostFrame.OP_LIST:
                    return HostFrame.text(0, list()).body();
                case HostFrame.OP_NEW:
                    create(request.text());
                    return new byte[0];
                case HostFrame.OP_INSERT:
                    insert(find(request.text()));
                    return new byte[0];
                case HostFrame.OP_EJECT:
                    eject();
                    return new byte[0];
                case HostFrame.OP_PRESENT:
                    return new byte[] {(byte) (card != null ? 1 : 0)};
                case HostFrame.OP_RESET:
                    inserted().reset();
                    return new byte[0];
                case HostFrame.OP_APDU:
                    return inserted().transmit(request.body());
                default:
                    throw new IllegalArgumentException("Thao tác lạ: " + request.code());
            }
        }

        private VirtualCard inserted() {
            if (card == null) {
                throw new IllegalStateException("Chưa cắm thẻ vào đầu đọc");
            }
            return card;
        }

        private void insert(VirtualCard next) {
            if (card != null && card != next) {
                throw new IllegalStateException("Đầu đọc đang có thẻ " + card.name() + ", hãy rút ra trước");
            }
            if (!next.take(this)) {
                throw new IllegalStateException("Thẻ " + next.name() + " đang cắm ở đầu đọc khác");
            }
            card = next;
        }

        void eject() {
            if (card != null) {
                card.release(this);
                card = null;
            }
        }
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : HostFrame.DEFAULT_PORT;
        CardHost host = new CardHost(port);
        for (String name : new String[] {"the-A", "the-B"}) {
            host.create(name);
        }
        System.out.println("card-host dang chay o cong " + host.port() + ", san 2 the trang: the-A, the-B.");
        System.out.println("Nhan Ctrl+C de tat (tat la mat cac the ao).");
    }
}
