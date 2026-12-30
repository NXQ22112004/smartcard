package canteen.api;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Khung tin giữa phần mềm và card-host qua TCP: mã 1 byte | độ dài 2 byte | nội dung.
 * Chiều đi: mã thao tác. Chiều về: 0 = xong, 1 = lỗi (nội dung là câu báo lỗi UTF-8).
 */
public record HostFrame(int code, byte[] body) {

    public static final int DEFAULT_PORT = 9026;

    public static final int OP_LIST = 'L';
    public static final int OP_NEW = 'N';
    public static final int OP_INSERT = 'I';
    public static final int OP_EJECT = 'E';
    public static final int OP_PRESENT = 'P';
    public static final int OP_RESET = 'R';
    public static final int OP_APDU = 'A';

    public static final int OK = 0;
    public static final int ERROR = 1;

    public static HostFrame text(int code, String text) {
        return new HostFrame(code, text.getBytes(StandardCharsets.UTF_8));
    }

    public String text() {
        return new String(body, StandardCharsets.UTF_8);
    }

    public void writeTo(DataOutputStream out) throws IOException {
        if (body.length > 0xFFFF) {
            throw new IOException("Khung tin quá dài: " + body.length);
        }
        out.writeByte(code);
        out.writeShort(body.length);
        out.write(body);
        out.flush();
    }

    public static HostFrame readFrom(DataInputStream in) throws IOException {
        int code = in.readUnsignedByte();
        byte[] body = new byte[in.readUnsignedShort()];
        in.readFully(body);
        return new HostFrame(code, body);
    }
}
