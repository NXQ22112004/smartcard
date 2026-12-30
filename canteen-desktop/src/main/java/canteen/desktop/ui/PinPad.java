package canteen.desktop.ui;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javafx.scene.control.Button;
import javafx.scene.layout.GridPane;

/**
 * Bàn phím số trên màn hình. Vị trí phím xáo lại mỗi lần mở để người đứng sau
 * không đoán được PIN qua chỗ bấm.
 */
public final class PinPad extends GridPane {

    private final SecureRandom random = new SecureRandom();
    private List<PinField> fields = List.of();
    private PinField active;

    public PinPad() {
        getStyleClass().add("pin-pad");
        shuffle();
    }

    /** Các ô mà bàn phím này gõ vào; ô đầy thì tự sang ô kế tiếp. */
    void attach(PinField... targets) {
        fields = List.of(targets);
        for (PinField field : fields) {
            field.focusedProperty().addListener((o, was, now) -> {
                if (now) {
                    active = field;
                }
            });
        }
        reset();
    }

    /** Xóa mọi ô, xáo phím, quay về ô đầu tiên. */
    void reset() {
        fields.forEach(PinField::clear);
        shuffle();
        active = fields.get(0);
        active.requestFocus();
    }

    private void shuffle() {
        List<Integer> digits = IntStream.range(0, 10).boxed().collect(Collectors.toList());
        Collections.shuffle(digits, random);
        getChildren().clear();
        for (int i = 0; i < 9; i++) {
            add(key(String.valueOf(digits.get(i)), "digit"), i % 3, i / 3);
        }
        add(key("Xóa", "wipe"), 0, 3);
        add(key(String.valueOf(digits.get(9)), "digit"), 1, 3);
        add(key("⌫", "back"), 2, 3);
    }

    private Button key(String label, String kind) {
        Button button = new Button(label);
        button.getStyleClass().add("pin-key");
        button.setFocusTraversable(false);
        button.setOnAction(e -> {
            switch (kind) {
                case "wipe" -> active.clear();
                case "back" -> active.deletePreviousChar();
                default -> type(label);
            }
        });
        return button;
    }

    private void type(String digit) {
        active.appendText(digit);
        int next = fields.indexOf(active) + 1;
        if (active.isFull() && next < fields.size()) {
            active = fields.get(next);
            active.requestFocus();
        }
    }
}
