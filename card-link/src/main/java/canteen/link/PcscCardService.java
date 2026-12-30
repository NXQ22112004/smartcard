package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import java.util.List;
import java.util.Locale;
import javax.smartcardio.Card;
import javax.smartcardio.CardChannel;
import javax.smartcardio.CardException;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.TerminalFactory;

/** Đầu đọc PC/SC: thẻ JCOP thật hoặc đầu đọc ảo của JCIDE. */
public final class PcscCardService implements CardService {

    private final CardTerminal terminal;
    private Card card;
    private CardChannel channel;

    PcscCardService(CardTerminal terminal) {
        this.terminal = terminal;
    }

    public static List<String> readers() {
        try {
            return TerminalFactory.getDefault().terminals().list().stream().map(CardTerminal::getName).toList();
        } catch (CardException e) {
            return List.of();   // Windows báo lỗi khi máy không có đầu đọc nào
        }
    }

    /** Mở đầu đọc theo tên; tên rỗng thì tự chọn, ưu tiên đầu đọc tiếp xúc (nơi JCIDE cắm thẻ ảo). */
    public static PcscCardService open(String readerName) throws CardOpException {
        List<CardTerminal> all;
        try {
            all = TerminalFactory.getDefault().terminals().list();
        } catch (CardException e) {
            all = List.of();
        }
        if (all.isEmpty()) {
            throw new CardOpException(Kind.DISCONNECTED,
                    "Không thấy đầu đọc thẻ nào. Với JCIDE: bật Enable PCSC Interface rồi bấm Run.");
        }
        return new PcscCardService(choose(all, readerName));
    }

    static CardTerminal choose(List<CardTerminal> all, String readerName) throws CardOpException {
        if (readerName == null || readerName.isBlank()) {
            return all.stream().filter(t -> isContact(t.getName())).findFirst().orElse(all.get(0));
        }
        return all.stream().filter(t -> t.getName().equalsIgnoreCase(readerName)).findFirst()
                .orElseThrow(() -> new CardOpException(Kind.DISCONNECTED, "Không có đầu đọc tên: " + readerName));
    }

    private static boolean isContact(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("contact") && !n.contains("contactless");
    }

    @Override
    public String name() {
        return terminal.getName();
    }

    @Override
    public boolean isCardPresent() throws CardOpException {
        try {
            return terminal.isCardPresent();
        } catch (CardException e) {
            throw lost(e);
        }
    }

    /** Không hỏi isCardPresent trước: đầu đọc ảo của JCIDE có thể báo sai dù vẫn kết nối được. */
    @Override
    public void connect() throws CardOpException {
        disconnect();
        try {
            card = connectAnyProtocol();
            channel = card.getBasicChannel();
        } catch (CardException e) {
            throw new CardOpException(Kind.DISCONNECTED, "Không kết nối được thẻ ở " + name(), e);
        }
    }

    private Card connectAnyProtocol() throws CardException {
        try {
            return terminal.connect("T=0");
        } catch (CardException e) {
            return terminal.connect("*");
        }
    }

    @Override
    public byte[] transmit(byte[] apdu) throws CardOpException {
        if (channel == null) {
            throw new CardOpException(Kind.DISCONNECTED, "Chưa kết nối thẻ");
        }
        try {
            return channel.transmit(new CommandAPDU(apdu)).getBytes();
        } catch (CardException | IllegalStateException e) {
            throw lost(e);
        }
    }

    @Override
    public void disconnect() {
        if (card != null) {
            try {
                card.disconnect(true);
            } catch (CardException e) {
                // Thẻ đã bị rút: đằng nào cũng mất nguồn
            }
        }
        card = null;
        channel = null;
    }

    @Override
    public void close() {
        disconnect();
    }

    private static CardOpException lost(Exception cause) {
        return new CardOpException(Kind.DISCONNECTED, "Mất kết nối với thẻ, hãy cắm lại", cause);
    }
}
