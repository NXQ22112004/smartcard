package canteen.link;

import canteen.api.CardOpException;
import java.util.function.Consumer;

/** Theo dõi cắm/rút thẻ trên luồng nền và báo khi có thay đổi. */
public final class CardWatcher implements AutoCloseable {

    private static final long INTERVAL_MS = 300;

    private final CardService service;
    private final Consumer<Boolean> onChange;
    private final Thread thread;

    /** {@code onChange} nhận true khi cắm, false khi rút. Giao diện JavaFX phải bọc bằng Platform.runLater. */
    public CardWatcher(CardService service, Consumer<Boolean> onChange) {
        this.service = service;
        this.onChange = onChange;
        this.thread = new Thread(this::watch, "card-watcher");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    private void watch() {
        boolean last = false;
        while (!Thread.currentThread().isInterrupted()) {
            boolean now = present();
            if (now != last) {
                last = now;
                onChange.accept(now);
            }
            try {
                Thread.sleep(INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Lỗi đầu đọc coi như không có thẻ. */
    private boolean present() {
        try {
            return service.isCardPresent();
        } catch (CardOpException e) {
            return false;
        }
    }

    @Override
    public void close() {
        thread.interrupt();
    }
}
