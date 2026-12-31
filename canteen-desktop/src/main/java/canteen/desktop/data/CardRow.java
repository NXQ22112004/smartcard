package canteen.desktop.data;

import java.security.PublicKey;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một dòng trong bảng cards, kèm tên chủ thẻ. Counter và số dư là lần đối soát gần nhất.
 * {@code publicKey} và {@code issuedAt} null khi chưa phát hành xong. */
public record CardRow(long cardId, String studentId, String fullName, Status status, PublicKey publicKey,
                      LocalDateTime issuedAt, LocalDate expiry, int lastCounter, int lastBalance) {

    /** Trạng thái theo sổ sách của trường, khác với trạng thái ghi trong chip. */
    public enum Status {
        PENDING("Đang phát hành"),
        ACTIVE("Hoạt động"),
        LOST("Báo mất"),
        /** Chủ thẻ đã được cấp thẻ mới. */
        REPLACED("Đã thay"),
        TERMINATED("Vô hiệu");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
