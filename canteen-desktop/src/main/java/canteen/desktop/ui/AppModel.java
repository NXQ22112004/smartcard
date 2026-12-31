package canteen.desktop.ui;

import canteen.api.CardOpException;
import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.desktop.data.AppConfig;
import canteen.desktop.data.DataException;
import canteen.desktop.data.StaffRepo.Staff;
import canteen.desktop.service.Backend;
import canteen.desktop.service.CardDesk;
import canteen.desktop.service.CardDesk.Found;
import canteen.desktop.service.ForgeryDemo;
import canteen.desktop.service.Verdict;
import canteen.desktop.service.WireTap;
import canteen.link.CardWatcher;
import canteen.link.PcscCardService;
import canteen.link.SimCardService;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;

/**
 * Trạng thái chung của mọi màn hình. Mọi việc chạm tới thẻ chạy lần lượt trên một luồng nền;
 * kết quả luôn về lại luồng giao diện nên màn hình không bao giờ bị treo khi chờ thẻ.
 */
public final class AppModel implements AutoCloseable {

    /** Câu thông báo hiện phía trên màn hình. */
    public record Notice(String text, boolean error) { }

    /** Khay thẻ ảo sau khi thêm một thẻ. */
    public record NewCard(String name, List<SimCardService.TrayCard> tray) { }

    private static final Notice QUIET = new Notice("", false);

    private final int hostPort;
    private final CardDesk desk = new CardDesk();
    private final WireTap wireTap = new WireTap(desk.log());
    private final Path folder;
    /** Ghi ở luồng nền, đọc ở mọi luồng. */
    private volatile Backend backend;
    /** Vì sao lần mở gần nhất hỏng, để thao tác nào vướng phải cũng nói đúng nguyên nhân. */
    private volatile String openError;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "card-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final ReadOnlyObjectWrapper<CardStatus> status = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<Verdict> verdict = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyStringWrapper database = new ReadOnlyStringWrapper("CSDL: đang mở…");
    private final ReadOnlyObjectWrapper<Staff> staff = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyBooleanWrapper pinOpen = new ReadOnlyBooleanWrapper();
    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
    private final ReadOnlyObjectWrapper<Notice> notice = new ReadOnlyObjectWrapper<>(QUIET);
    private final ReadOnlyObjectWrapper<SimCardService> tray = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<NewCard> trayChanged = new ReadOnlyObjectWrapper<>();
    private CardWatcher watcher;
    /** Số việc đang chờ hoặc đang chạy; chỉ đụng tới trên luồng giao diện. */
    private int running;
    private boolean opening;

    /** {@code folder}: thư mục chứa cấu hình, CSDL H2 và kho khóa của trường. */
    public AppModel(int hostPort, Path folder) {
        this.hostPort = hostPort;
        this.folder = folder;
    }

    /** Thẻ đang cắm; null là không có thẻ. */
    public ReadOnlyObjectProperty<CardStatus> statusProperty() {
        return status.getReadOnlyProperty();
    }

    /** Thẻ đang cắm là thật hay giả; null là không có thẻ. */
    public ReadOnlyObjectProperty<Verdict> verdictProperty() {
        return verdict.getReadOnlyProperty();
    }

    /** Câu ngắn cho biết đang dùng CSDL nào. */
    public ReadOnlyStringProperty databaseProperty() {
        return database.getReadOnlyProperty();
    }

    /** Nhân viên đang đăng nhập; null là không có ai. */
    public ReadOnlyObjectProperty<Staff> staffProperty() {
        return staff.getReadOnlyProperty();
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

    /** Đổi mỗi khi khay thẻ ảo có thêm thẻ. */
    public ReadOnlyObjectProperty<NewCard> trayChangedProperty() {
        return trayChanged.getReadOnlyProperty();
    }

    /** @throws DataException nếu CSDL hoặc kho khóa chưa mở được */
    Backend backend() {
        if (backend == null) {
            throw new DataException((openError == null ? "Chưa mở được CSDL hoặc kho khóa." : openError)
                    + " Sửa xong thì bấm Kết nối để thử lại. Cấu hình nằm ở " + folder.resolve(AppConfig.FILE));
        }
        return backend;
    }

    boolean backendReady() {
        return backend != null;
    }

    CardDesk desk() {
        return desk;
    }

    WireTap wireTap() {
        return wireTap;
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

    // ---- CSDL và kho khóa ----

    /** Mở CSDL và kho khóa; lần chạy đầu tự tạo cả hai. Đang mở rồi thì thôi. */
    void openBackend() {
        if (backend != null || opening) {
            return;
        }
        opening = true;
        background(() -> {
            backend = Backend.open(AppConfig.load(folder));
            desk.setGate(backend.auth());
            return backend.databaseName();
        }, name -> {
            opening = false;
            database.set("CSDL: " + name);
        }, error -> {
            opening = false;
            openError = Messages.of(error);
            database.set("CSDL: LỖI");
        });
    }

    // ---- Nhân viên ----

    void login(String username, String password, boolean firstAdmin) {
        background(() -> firstAdmin ? backend().access().createFirstAdmin(username, password)
                : backend().access().login(username, password), found -> {
            staff.set(found);
            say("Xin chào " + found.username() + ", bạn đang dùng quyền " + found.role().label() + ".");
        });
    }

    void logout() {
        background(() -> {
            backend().access().logout();
            return null;
        }, done -> {
            staff.set(null);
            say("Đã đăng xuất");
        });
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
    void changeTray(Callable<Found> change, String message) {
        background(() -> {
            desk.endSession();
            return change.call();
        }, found -> cardChanged(found, message));
    }

    /** Vừa làm một việc ngoài {@link #onCard} khiến thẻ đổi trạng thái. */
    void showCard(Found found, String message) {
        cardChanged(found, message);
        say(message);
    }

    private void cardChanged(Found found, String message) {
        pinOpen.set(false);
        show(found);
        if (found != null && !found.verdict().kind().usable()) {
            warn(found.verdict().message());
        } else {
            say(message);
        }
    }

    private void show(Found found) {
        status.set(found == null ? null : found.status());
        verdict.set(found == null ? null : found.verdict());
    }

    /** Sổ sách của một thẻ vừa đổi (báo mất chẳng hạn): đúng thẻ đang cắm thì kiểm lại luôn. */
    void recheckCard(long cardId, String message) {
        if (status.get() == null || Long.parseUnsignedLong(status.get().cardId(), 16) != cardId) {
            say(message);
        } else {
            background(desk::connect, found -> cardChanged(found, message));
        }
    }

    /** Chỉ để demo: chép mã của thẻ đang cắm sang một thẻ trắng rồi cắm thẻ đó vào thay. */
    void insertForgery() {
        CardStatus real = status.get();
        SimCardService cards = tray.get();
        if (cards == null || real == null || real.state() == CardState.BLANK || !verdict.get().kind().usable()) {
            warn("Hãy cắm một thẻ ảo đã phát hành trước, để có thẻ thật mà chép");
            return;
        }
        background(() -> {
            String name = freeName(cards, "gia-");
            cards.createCard(name);
            desk.endSession();
            cards.eject();
            cards.insert(name);
            desk.run(session -> {
                ForgeryDemo.write(session, real.cardId());
                return null;
            });
            Found fake = desk.connect();
            Platform.runLater(() -> cardChanged(fake, ""));
            return new NewCard(name, cards.cards());
        }, trayChanged::set);
    }

    void addBlankCard() {
        SimCardService cards = tray.get();
        background(() -> {
            String name = freeName(cards, "the-");
            cards.createCard(name);
            return new NewCard(name, cards.cards());
        }, added -> {
            trayChanged.set(added);
            say("Đã thêm thẻ trắng " + added.name() + " vào khay");
        });
    }

    private static String freeName(SimCardService cards, String prefix) throws CardOpException {
        List<String> used = new ArrayList<>();
        cards.cards().forEach(c -> used.add(c.name()));
        int n = 1;
        while (used.contains(prefix + n)) {
            n++;
        }
        return prefix + n;
    }

    // ---- Chạy việc trên luồng nền ----

    /** Gửi lệnh xuống thẻ, sau đó đọc lại trạng thái để thanh trên cùng luôn đúng. */
    <T> void onCard(CardDesk.Step<T> step, Consumer<T> onDone) {
        onCard(step, onDone, error -> { });
    }

    <T> void onCard(CardDesk.Step<T> step, Consumer<T> onDone, Consumer<Exception> onError) {
        background(() -> {
            try {
                return desk.run(step);
            } finally {
                Found now = refreshed();   // cả khi lỗi: nhập sai PIN làm đổi số lần còn lại
                Platform.runLater(() -> show(now));
            }
        }, onDone, onError);
    }

    private Found refreshed() {
        try {
            return desk.refresh();
        } catch (CardOpException e) {
            return null;   // thẻ vừa bị rút
        }
    }

    <T> void background(Callable<T> job, Consumer<T> onDone) {
        background(job, onDone, error -> { });
    }

    <T> void background(Callable<T> job, Consumer<T> onDone, Consumer<Exception> onError) {
        if (worker.isShutdown()) {
            return;   // cửa sổ đang đóng mà đầu đọc còn báo rút thẻ
        }
        running++;
        busy.set(true);
        worker.execute(() -> {
            T result;
            try {
                result = job.call();
            } catch (Exception e) {
                Platform.runLater(() -> {
                    busy.set(--running > 0);
                    if (Messages.closesPinSession(e)) {
                        pinOpen.set(false);
                    }
                    warn(Messages.of(e));
                    onError.accept(e);
                });
                return;
            }
            Platform.runLater(() -> {
                busy.set(--running > 0);
                onDone.accept(result);
            });
        });
    }

    /** Trả thẻ ảo về khay để lần mở sau cắm lại được ngay. */
    @Override
    public void close() {
        worker.shutdown();
        try {
            // Chờ việc đang dở, không ngắt ngang: ngắt lúc H2 đang ghi file là hỏng CSDL
            worker.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        stopWatching();
        desk.close();
        if (backend != null) {
            backend.close();
        }
    }
}
