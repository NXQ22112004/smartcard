package canteen.desktop.ui;

import canteen.api.Codec;
import canteen.api.ProfileRecord;
import canteen.link.ProfileService;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javafx.fxml.FXML;
import javafx.scene.control.TextArea;

/** Demo bảo mật: đọc trộm bộ nhớ thẻ, và cắm một thẻ giả chép mã của thẻ thật. */
public final class AttackView implements Views.Screen {

    private static final int ROW = 16;

    private final AppModel model;

    @FXML private TextArea raw;
    @FXML private TextArea plain;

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
    }

    private record Stolen(byte[] profile, byte[] photo) { }

    @FXML
    private void steal() {
        model.onCard(session -> {
            ProfileService card = new ProfileService(session);
            return new Stolen(card.readRawProfile(), card.readRawPhotoStart());
        }, found -> {
            raw.setText("IV\n" + dump(Arrays.copyOf(found.profile(), ROW))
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
