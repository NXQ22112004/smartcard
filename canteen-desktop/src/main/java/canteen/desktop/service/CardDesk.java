package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.link.ApduLog;
import canteen.link.CardIssuer;
import canteen.link.CardService;
import canteen.link.CardSession;
import canteen.link.SchoolSigner;

/**
 * Quầy thẻ: giữ đầu đọc đang dùng và phiên làm việc với thẻ nằm trong đó.
 * Mở phiên nào cũng qua {@link Gate} kiểm thẻ trước, nên không thao tác nào chạy được trên thẻ giả.
 * Mỗi lúc chỉ một thao tác chạy, thao tác khác phải đợi.
 */
public final class CardDesk implements AutoCloseable {

    @FunctionalInterface
    public interface Step<T> {
        T run(CardSession session) throws CardOpException;
    }

    /** Kiểm một thẻ vừa cắm vào, xem {@link CardAuthService}. */
    @FunctionalInterface
    public interface Gate {
        Verdict check(CardSession session) throws CardOpException;
    }

    /** Thẻ đang cắm và kết quả kiểm nó. */
    public record Found(CardStatus status, Verdict verdict) { }

    private final ApduLog log = new ApduLog();
    private Gate gate = session -> new Verdict(Verdict.Kind.UNCHECKED, "Chưa kiểm được thẻ vì chưa mở được CSDL");
    private CardService reader;
    private CardSession session;
    private Verdict verdict;

    public ApduLog log() {
        return log;
    }

    public synchronized void setGate(Gate next) {
        gate = next;
    }

    /** Đổi sang đầu đọc khác, đóng đầu đọc cũ. */
    public synchronized void use(CardService next) {
        close();
        reader = next;
    }

    /** Cấp nguồn lại cho thẻ, chọn applet và kiểm thẻ. */
    public synchronized Found connect() throws CardOpException {
        endSession();
        openSession();
        return new Found(session.lastStatus(), verdict);
    }

    /** Chạy một thao tác; chưa có phiên thì tự mở. Mất kết nối thì bỏ phiên để lần sau mở lại. */
    public synchronized <T> T run(Step<T> step) throws CardOpException {
        openSession();
        if (!verdict.kind().usable()) {
            throw new CardOpException(Kind.NOT_TRUSTED, verdict.message());
        }
        return guarded(() -> step.run(session));
    }

    /**
     * Vô hiệu vĩnh viễn thẻ đang cắm. Làm được cả với thẻ báo mất, đã thay: đây chính là lúc thu hồi chúng.
     *
     * @return mã thẻ
     */
    synchronized long terminate(SchoolSigner school) throws CardOpException {
        openSession();
        verdict = guarded(() -> gate.check(session));   // việc không làm lại được, kiểm thẻ lần nữa cho chắc
        if (!verdict.kind().provenGenuine()) {
            throw new CardOpException(Kind.NOT_TRUSTED, "Chỉ vô hiệu được thẻ thật do trường cấp. " + verdict.message());
        }
        return guarded(() -> {
            new CardIssuer(session).terminate(school);
            return Long.parseUnsignedLong(session.lastStatus().cardId(), 16);
        });
    }

    /** Đọc lại trạng thái thẻ đang cắm; null nếu không còn phiên nào. Thẻ vừa phát hành hoặc vừa gia hạn thì kiểm lại. */
    public synchronized Found refresh() throws CardOpException {
        if (session == null) {
            return null;
        }
        return guarded(() -> {
            CardStatus now = session.status();
            boolean justIssued = verdict.kind() == Verdict.Kind.BLANK && now.state() != CardState.BLANK;
            if (justIssued || verdict.kind() == Verdict.Kind.EXPIRED) {
                verdict = gate.check(session);
            }
            return new Found(now, verdict);
        });
    }

    private void openSession() throws CardOpException {
        if (reader == null) {
            throw new CardOpException(Kind.DISCONNECTED, "Chưa kết nối đầu đọc");
        }
        if (session == null) {
            session = CardSession.open(reader, log);
            verdict = guarded(() -> gate.check(session));
        }
    }

    private <T> T guarded(CardSession.Work<T> work) throws CardOpException {
        try {
            return work.run();
        } catch (CardOpException e) {
            if (e.kind() == Kind.DISCONNECTED) {
                session = null;
            }
            throw e;
        }
    }

    /** Ngắt nguồn thẻ: phiên PIN và khóa giải mã trong thẻ mất ngay. */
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
