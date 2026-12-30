package canteen.link;

import canteen.api.CardOpException;

/**
 * Một đầu đọc thẻ. Phần còn lại của phần mềm chỉ biết interface này, nên đổi giữa
 * thẻ ảo, JCIDE và thẻ thật không phải sửa giao diện hay nghiệp vụ.
 */
public interface CardService extends AutoCloseable {

    String name();

    boolean isCardPresent() throws CardOpException;

    /** Cấp nguồn cho thẻ đang nằm trong đầu đọc. */
    void connect() throws CardOpException;

    /** Gửi một APDU thô, nhận dữ liệu + 2 byte mã trạng thái. */
    byte[] transmit(byte[] apdu) throws CardOpException;

    /** Ngắt nguồn thẻ: mọi thứ trong RAM của thẻ (phiên PIN, khóa AES) mất ngay. */
    void disconnect();

    @Override
    void close();
}
