package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.api.CardStatus;
import canteen.desktop.service.CardDesk;
import canteen.desktop.service.IssuanceService;
import canteen.link.CardSession;
import canteen.link.CardWatcher;
import canteen.link.PcscCardService;
import canteen.link.SimCardService;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

/**
 * Trạng thái chung của mọi màn hình. Mọi việc chạm tới thẻ chạy lần lượt trên một luồng nền;
 * kết quả luôn về lại luồng giao diện nên màn hình không bao giờ bị treo khi chờ thẻ.
 */
public final class AppModel implements AutoCloseable {

    /** Câu thông báo hiện phía trên màn hình. */
    public record Notice(String text, boolean error) { }

    private static final Notice QUIET = new Notice("", false);

    private final int hostPort;
    private final CardDesk desk = new CardDesk();
    private final IssuanceService issuance = new IssuanceService();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "card-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final ReadOnlyObjectWrapper<CardStatus> status = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyBooleanWrapper pinOpen = new ReadOnlyBooleanWrapper();
    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
    private final ReadOnlyObjectWrapper<Notice> notice = new ReadOnlyObjectWrapper<>(QUIET);
    private final ReadOnlyObjectWrapper<SimCardService> tray = new ReadOnlyObjectWrapper<>();
    private CardWatcher watcher;

    public AppModel(int hostPort) {
        this.hostPort = hostPort;
    }

    /** Thẻ đang cắm; null là không có thẻ. */
    public ReadOnlyObjectProperty<CardStatus> statusProperty() {
        return status.getReadOnlyProperty();
    }

    /** Thẻ đang mở phiên PIN. */
    public ReadOnlyBooleanProperty pinOpenProperty() {
        return pinOpen.getReadOnlyProperty();
    }

    public ReadOnlyBooleanProperty busyProperty() {
        return busy.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Notice> noticeProperty() {
        return notice.getReadOnlyProperty();
    }

    /** Khay thẻ ảo; null khi đang dùng đầu đọc thật hoặc JCIDE. */
    public ReadOnlyObjectProperty<SimCardService> trayProperty() {
        return tray.getReadOnlyProperty();
    }

    IssuanceService issuance() {
        return issuance;
    }

    CardDesk desk() {
        return desk;
    }

    void say(String text) {
        notice.set(new Notice(text, false));
    }

    void warn(String text) {
        notice.set(new Notice(text, true));
    }

    void quiet() {
        notice.set(QUIET);
    }

    void setPinOpen(boolean open) {
        pinOpen.set(open);
    }

    // ---- Đầu đọc và khay thẻ ảo ----

    void useCardHost(Consumer<List<SimCardService.TrayCard>> onCards) {
        background(() -> {
            stopWatching();
            desk.close();
            SimCardService reader = new SimCardService(hostPort);
            desk.use(reader);
            Platform.runLater(() -> tray.set(reader));
            return reader.cards();
        }, onCards);
    }

    /** JCIDE hoặc đầu đọc thật. Đầu đọc ảo của JCIDE có thể không báo cắm/rút, nên thử kết nối luôn. */
    void useReader(String readerName) {
        background(() -> {
            stopWatching();
            desk.close();
            PcscCardService reader = PcscCardService.open(readerName);
            desk.use(reader);
            Platform.runLater(() -> tray.set(null));
            // Theo dõi trước rồi mới kết nối: chưa có thẻ thì cắm vào lúc nào nhận lúc đó
            watcher = new CardWatcher(reader, present -> Platform.runLater(present ? this::cardArrived : this::cardGone));
            return desk.connect();
        }, found -> cardChanged(found, "Đã nhận thẻ ở " + readerName));
    }

    private void cardArrived() {
        if (status.get() == null) {
            background(desk::connect, found -> cardChanged(found, "Đã nhận thẻ"));
        }
    }

    private void cardGone() {
        background(() -> {
            desk.endSession();
            return null;
        }, none -> cardChanged(null, "Thẻ đã rút ra"));
    }

    private void stopWatching() {
        if (watcher != null) {
            watcher.close();
            watcher = null;
        }
    }

    /** Thao tác với khay thẻ ảo. Luôn đóng phiên trước: thẻ sắp đổi, phiên cũ không còn đúng. */
    void changeTray(Callable<CardStatus> change, String message) {
        background(() -> {
            desk.endSession();
            return change.call();
        }, found -> cardChanged(found, message));
    }

    private void cardChanged(CardStatus found, String message) {
        pinOpen.set(false);
        status.set(found);
        say(message);
    }

    // ---- Chạy việc trên luồng nền ----

    /** Gửi lệnh xuống thẻ, sau đó đọc lại trạng thái để thanh trên cùng luôn đúng. */
    <T> void onCard(CardDesk.Step<T> step, Consumer<T> onDone) {
        onCard(step, onDone, error -> { });
    }

    <T> void onCard(CardDesk.Step<T> step, Consumer<T> onDone, Consumer<Exception> onError) {
        background(() -> {
            try {
                T result = desk.run(step);
                refreshStatus();
                return result;
            } catch (CardOpException e) {
                if (e.kind() == CardOpException.Kind.DISCONNECTED) {
                    Platform.runLater(() -> status.set(null));
                } else {
                    refreshStatus();   // nhập sai PIN làm đổi số lần còn lại
                }
                throw e;
            }
        }, onDone, onError);
    }

    private void refreshStatus() throws CardOpException {
        CardStatus now = desk.run(CardSession::status);
        Platform.runLater(() -> status.set(now));
    }

    <T> void background(Callable<T> job, Consumer<T> onDone) {
        background(job, onDone, error -> { });
    }

    private <T> void background(Callable<T> job, Consumer<T> onDone, Consumer<Exception> onError) {
        busy.set(true);
        worker.execute(() -> {
            T result;
            try {
                result = job.call();
            } catch (Exception e) {
                Platform.runLater(() -> {
                    busy.set(false);
                    if (Messages.closesPinSession(e)) {
                        pinOpen.set(false);
                    }
                    warn(Messages.of(e));
                    onError.accept(e);
                });
                return;
            }
            Platform.runLater(() -> {
                busy.set(false);
                onDone.accept(result);
            });
        });
    }

    /** Trả thẻ ảo về khay để lần mở sau cắm lại được ngay. */
    @Override
    public void close() {
        worker.shutdownNow();
        stopWatching();
        desk.close();
    }
}
