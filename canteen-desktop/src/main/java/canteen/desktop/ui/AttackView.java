package canteen.desktop.ui;

import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.desktop.service.CardDesk;
import canteen.desktop.service.Money;
import canteen.link.ProfileService;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Arrays;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;

/** Demo bảo mật: đọc trộm bộ nhớ thẻ, cắm thẻ giả, chủ thẻ gian lận tự nạp tiền. */
public final class AttackView implements Views.Screen {

    private static final int ROW = 16;
    private static final int FAKE_AMOUNT = 1000;

    private final AppModel model;

    @FXML private TextArea raw;
    @FXML private TextArea plain;
    @FXML private Label moneyResult;

    public AttackView(AppModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        model.statusProperty().addListener((o, was, now) -> {
            if (now == null) {
                clear();
            }
        });
        model.pinOpenProperty().addListener((o, was, open) -> {
            if (!open) {
                plain.clear();
            }
        });
    }

    private void clear() {
        raw.clear();
        plain.clear();
        moneyResult.setText("");
    }

    private record Stolen(byte[] profile, byte[] photo, byte[] wallet) { }

    @FXML
    private void steal() {
        model.onCard(session -> {
            ProfileService card = new ProfileService(session);
            return new Stolen(card.readRawProfile(), card.readRawPhotoStart(),
                    session.send(Commands.readRawWallet()));
        }, found -> {
            raw.setText("Ví tiền (IV rồi bản mã)\n" + dump(Arrays.copyOf(found.wallet(), 2 * ROW))
                    + "\nIV của hồ sơ\n" + dump(Arrays.copyOf(found.profile(), ROW))
                    + "\nHồ sơ\n" + dump(Arrays.copyOfRange(found.profile(), ROW, found.profile().length))
                    + (found.photo().length == 0 ? "" : "\nKhối ảnh đầu tiên\n" + dump(found.photo())));
            raw.setScrollTop(0);
            model.say("Đọc được mà không cần PIN, nhưng chỉ thấy dữ liệu đã mã hóa");
        });
    }

    @FXML
    private void readNormally() {
        model.onCard(session -> new ProfileService(session).readProfile(), this::showPlain);
    }

    private void showPlain(ProfileRecord profile) {
        plain.setText("Hồ sơ\n" + dump(profile.toBytes()));
        model.say("Đã nhập PIN nên thẻ giải mã rồi mới trả ra: đọc được tên, lớp, SĐT");
    }

    @FXML
    private void insertForgery() {
        model.insertForgery();
    }

    // ---- Gian lận tiền ----

    /** Chủ thẻ biết PIN của mình nhưng không có khóa riêng của trường: chữ ký chỉ có thể bịa ra. */
    @FXML
    private void forgeTopUp() {
        byte[] nonce = new byte[Commands.NONCE_LEN];
        byte[] signature = new byte[Commands.RSA_LEN];
        SecureRandom random = new SecureRandom();
        random.nextBytes(nonce);
        random.nextBytes(signature);
        signature[0] = 0;   // số nhỏ hơn mô-đun, để thẻ từ chối vì sai chữ ký chứ không phải vì sai dạng
        cheat(session -> session.send(Commands.topUp(FAKE_AMOUNT, Codec.toDays(LocalDate.now()),
                session.status().counter(), nonce, signature)), "Tự nạp " + Money.text(FAKE_AMOUNT));
    }

    /** Gửi lại y nguyên lệnh nạp thật đã nghe lén được: chữ ký đúng, nhưng counter đã dùng rồi. */
    @FXML
    private void replayTopUp() {
        byte[] old = model.wireTap().lastTopUp();
        if (old == null) {
            model.warn("Chưa nghe lén được lệnh nào. Hãy nạp tiền một lần ở màn Nạp tiền, cho đúng thẻ này.");
            return;
        }
        cheat(session -> session.send(Commands.raw("TOPUP CŨ", old)), "Gửi lại lệnh nạp cũ");
    }

    private void cheat(CardDesk.Step<byte[]> trick, String what) {
        moneyResult.setText("");
        model.onCard(trick, accepted -> moneyResult.setText(what + ": THẺ NHẬN. Có lỗ hổng, phải xem lại applet!"),
                error -> moneyResult.setText(what + ": " + Messages.of(error)));
    }

    /** Mỗi dòng 16 byte (một khối AES), bên phải là chữ đọc được; byte không phải chữ thì hiện dấu chấm. */
    static String dump(byte[] data) {
        StringBuilder text = new StringBuilder();
        for (int from = 0; from < data.length; from += ROW) {
            byte[] row = Arrays.copyOfRange(data, from, Math.min(from + ROW, data.length));
            String hex = Codec.hex(row).replace(" ", "").replaceAll("(.{8})", "$1 ");
            text.append(String.format("%-37s", hex))
                    .append(new String(row, StandardCharsets.ISO_8859_1).replaceAll("[^ -~]", "."))
                    .append('\n');
        }
        return text.toString();
    }

    @Override
    public void shown() { }

    @Override
    public void hidden() {
        clear();
    }
}
