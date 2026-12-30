package canteen.desktop.ui;

import javafx.scene.control.PasswordField;
import javafx.scene.control.TextFormatter;

/** Ô nhập PIN hoặc PUK: chỉ nhận chữ số, đủ số thì không gõ thêm được. */
public final class PinField extends PasswordField {

    private int digits = 6;

    public PinField() {
        setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0," + digits + "}") ? change : null));
        getStyleClass().add("pin-field");
    }

    public int getDigits() {
        return digits;
    }

    public void setDigits(int digits) {
        this.digits = digits;
    }

    boolean isFull() {
        return getLength() == digits;
    }

    /** @throws IllegalArgumentException nếu chưa gõ đủ số */
    char[] value(String what) {
        if (!isFull()) {
            throw new IllegalArgumentException(what + " phải có đúng " + digits + " chữ số");
        }
        return getText().toCharArray();
    }

    /** Lấy PIN mới và so với ô nhập lại. */
    static char[] confirmed(PinField field, PinField again) {
        char[] value = field.value("PIN mới");
        if (!again.getText().equals(field.getText())) {
            throw new IllegalArgumentException("Hai lần nhập PIN không giống nhau");
        }
        return value;
    }
}
