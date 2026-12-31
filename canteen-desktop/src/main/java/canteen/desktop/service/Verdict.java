package canteen.desktop.service;

/** Kết quả kiểm một thẻ lúc vừa cắm vào. {@code message} là câu giải thích cho người dùng. */
public record Verdict(Kind kind, String message) {

    public enum Kind {
        BLANK("Thẻ trắng", true),
        GENUINE("Thẻ thật", true),
        EXPIRED("Hết hạn", true),
        FORGED("THẺ GIẢ", false),
        UNKNOWN("Thẻ lạ", false),
        LOST("Báo mất", false),
        REPLACED("Đã thay", false),
        TERMINATED("Vô hiệu", false),
        UNCHECKED("Chưa kiểm được", false);

        private final String label;
        private final boolean usable;

        Kind(String label, boolean usable) {
            this.label = label;
            this.usable = usable;
        }

        public String label() {
            return label;
        }

        /** Chữ ký của thẻ đã khớp, dù thẻ còn hiệu lực hay không. */
        public boolean provenGenuine() {
            return this == GENUINE || this == EXPIRED || this == LOST || this == REPLACED;
        }

        /** false: phần mềm không gửi thêm lệnh nào cho thẻ này. */
        public boolean usable() {
            return usable;
        }
    }
}
