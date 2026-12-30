package canteen.api;

/** Vòng đời của thẻ. */
public enum CardState {
    BLANK(0, "Chưa phát hành"),
    ACTIVE(1, "Hoạt động"),
    PIN_BLOCKED(2, "Khóa PIN"),
    TERMINATED(3, "Vô hiệu");

    private final int code;
    private final String label;

    CardState(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public String label() {
        return label;
    }

    static CardState of(int code) {
        for (CardState s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        throw new IllegalArgumentException("Mã trạng thái thẻ lạ: " + code);
    }
}
