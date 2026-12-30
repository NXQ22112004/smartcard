package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardStatus;
import canteen.link.ApduLog;
import canteen.link.CardService;
import canteen.link.CardSession;

/**
 * Quầy thẻ: giữ đầu đọc đang dùng và phiên làm việc với thẻ nằm trong đó.
 * Mỗi lúc chỉ một thao tác chạy, thao tác khác phải đợi.
 */
public final class CardDesk implements AutoCloseable {

    @FunctionalInterface
    public interface Step<T> {
        T run(CardSession session) throws CardOpException;
    }

    private final ApduLog log = new ApduLog();
    private CardService reader;
    private CardSession session;

    public ApduLog log() {
        return log;
    }

    /** Đổi sang đầu đọc khác, đóng đầu đọc cũ. */
    public synchronized void use(CardService next) {
        close();
        reader = next;
    }

    /** Cấp nguồn lại cho thẻ và chọn applet. */
    public synchronized CardStatus connect() throws CardOpException {
        endSession();
        return run(CardSession::lastStatus);   // mở phiên đã đọc trạng thái rồi
    }

    /** Chạy một thao tác; chưa có phiên thì tự mở. Mất kết nối thì bỏ phiên để lần sau mở lại. */
    public synchronized <T> T run(Step<T> step) throws CardOpException {
        if (reader == null) {
            throw new CardOpException(Kind.DISCONNECTED, "Chưa kết nối đầu đọc");
        }
        if (session == null) {
            session = CardSession.open(reader, log);
        }
        try {
            return step.run(session);
        } catch (CardOpException e) {
            if (e.kind() == Kind.DISCONNECTED) {
                session = null;
            }
            throw e;
        }
    }

    /** Ngắt nguồn thẻ: phiên PIN trong thẻ mất ngay. */
    public synchronized void endSession() {
        if (session != null) {
            session.close();
            session = null;
        }
    }

    @Override
    public synchronized void close() {
        endSession();
        if (reader != null) {
            reader.close();
            reader = null;
        }
    }
}
