package canteen.link;

import canteen.api.Codec;
import canteen.api.Command;
import canteen.api.Sw;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Nhật ký APDU để chiếu lúc demo. PIN và PUK luôn hiện thành **. */
public final class ApduLog {

    private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();

    public void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    void sent(Command command) {
        write(">> " + command.toLogString() + "   " + command.name());
    }

    void received(byte[] data, int sw, long millis) {
        String hex = data.length == 0 ? "" : Codec.hex(data) + " ";
        write("<< " + hex + String.format("%02X %02X", sw >> 8, sw & 0xFF)
                + "   " + Sw.describe(sw) + " (" + millis + " ms)");
    }

    void note(String text) {
        write("-- " + text);
    }

    private void write(String line) {
        listeners.forEach(l -> l.accept(line));
    }
}
