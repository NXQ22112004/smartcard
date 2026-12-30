package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardStatus;
import canteen.api.Command;
import canteen.api.Commands;
import canteen.api.Sw;
import java.util.Arrays;
import java.util.concurrent.locks.ReentrantLock;

/** Một phiên làm việc với thẻ: từ lúc chọn applet đến lúc rút thẻ. */
public final class CardSession implements AutoCloseable {

    /** Một chuỗi lệnh phải chạy liền nhau, ví dụ VERIFY_PIN rồi PAY. */
    @FunctionalInterface
    public interface Work<T> {
        T run() throws CardOpException;
    }

    private final CardService service;
    private final ApduLog log;
    private final ReentrantLock lock = new ReentrantLock();
    private CardStatus lastStatus;

    private CardSession(CardService service, ApduLog log) {
        this.service = service;
        this.log = log;
    }

    /** Cấp nguồn, chọn applet, kiểm tra phiên bản bảng lệnh. */
    public static CardSession open(CardService service, ApduLog log) throws CardOpException {
        CardSession session = new CardSession(service, log);
        service.connect();
        log.note("Kết nối thẻ ở " + service.name());
        try {
            session.selectApplet();
            int version = session.status().version();
            if (version != Commands.PROTOCOL_VERSION) {
                throw new CardOpException(Kind.INCOMPATIBLE, String.format(
                        "Thẻ dùng bảng lệnh %02X, phần mềm dùng %02X", version, Commands.PROTOCOL_VERSION));
            }
            return session;
        } catch (CardOpException e) {
            session.close();
            throw e;
        }
    }

    private void selectApplet() throws CardOpException {
        try {
            send(Commands.select());
        } catch (CardOpException e) {
            if (e.sw() < 0) {
                throw e;   // mất kết nối, không phải thẻ từ chối
            }
            throw new CardOpException(Kind.INCOMPATIBLE, "Thẻ này không có applet căn tin", e);
        }
    }

    /** Gửi một lệnh; mã trạng thái khác 9000 thành {@link CardOpException}. */
    public byte[] send(Command command) throws CardOpException {
        lock.lock();
        try {
            log.sent(command);
            byte[] apdu = command.toBytes();
            long start = System.nanoTime();
            byte[] reply;
            try {
                reply = service.transmit(apdu);
            } finally {
                Arrays.fill(apdu, (byte) 0);
                command.wipeSecret();
            }
            if (reply.length < 2) {
                throw new CardOpException(Kind.DISCONNECTED, "Thẻ trả lời thiếu mã trạng thái");
            }
            byte[] data = Arrays.copyOf(reply, reply.length - 2);
            int sw = (reply[reply.length - 2] & 0xFF) << 8 | reply[reply.length - 1] & 0xFF;
            log.received(data, sw, (System.nanoTime() - start) / 1_000_000);
            if (sw != Sw.OK) {
                throw new CardOpException(command.name(), sw);
            }
            return data;
        } finally {
            lock.unlock();
        }
    }

    /** Giữ thẻ cho trọn một chuỗi lệnh, luồng khác phải đợi. */
    public <T> T exclusive(Work<T> work) throws CardOpException {
        lock.lock();
        try {
            return work.run();
        } finally {
            lock.unlock();
        }
    }

    public CardStatus status() throws CardOpException {
        byte[] data = send(Commands.getStatus());
        try {
            lastStatus = CardStatus.parse(data);
            return lastStatus;
        } catch (IllegalArgumentException e) {
            throw new CardOpException(Kind.INCOMPATIBLE, "Phản hồi trạng thái không đúng bảng lệnh", e);
        }
    }

    /** Trạng thái đọc được lần gần nhất, không gửi thêm lệnh. */
    public CardStatus lastStatus() {
        return lastStatus;
    }

    @Override
    public void close() {
        lock.lock();
        try {
            service.disconnect();
            log.note("Ngắt kết nối thẻ");
        } finally {
            lock.unlock();
        }
    }
}
