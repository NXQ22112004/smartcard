package canteen.desktop.data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một dòng trong sổ giao dịch. {@code counter} và {@code balance} null khi chưa CONFIRMED. */
public record TxRow(long id, long cardId, Type type, int amount, Status status, int expectedCounter,
                    Integer counter, Integer balance, LocalDate day, boolean signed, LocalDateTime createdAt) {

    public enum Type {
        TOPUP("Nạp tiền"),
        PAY("Thanh toán"),
        /** Nạp số dư của thẻ cũ sang thẻ mới. Trên thẻ là lệnh nạp, nhưng không phải tiền mới thu. */
        TRANSFER("Chuyển từ thẻ cũ");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /** Trên thẻ, giao dịch này là nạp ('T') hay trả ('P'). */
        public boolean addsMoney() {
            return this != PAY;
        }
    }

    public enum Status { PENDING, CONFIRMED, FAILED }
}
