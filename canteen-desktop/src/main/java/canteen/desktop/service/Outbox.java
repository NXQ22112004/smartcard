package canteen.desktop.service;

import canteen.api.Codec;
import canteen.api.Receipt;
import canteen.desktop.data.DataException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Hộp biên nhận chờ: thẻ đã trừ hoặc cộng tiền mà CSDL đang lỗi thì biên nhận cất tạm ra file,
 * lần sau CSDL chạy lại thì ghi vào sổ. Biên nhận có chữ ký của thẻ nên không được phép mất.
 */
final class Outbox {

    static final String FILE = "bien-nhan-cho.txt";

    record Item(long transactionId, int balance, int counter, byte[] nonce, byte[] signature) { }

    private final Path file;

    Outbox(Path folder) {
        file = folder.resolve(FILE);
    }

    void add(long transactionId, Receipt r) {
        String line = String.join(";", Long.toString(transactionId), Integer.toString(r.balance()),
                Integer.toString(r.counter()), Codec.hex(r.nonce()), Codec.hex(r.signature())) + "\n";
        try {
            Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND,
                    StandardOpenOption.SYNC);
        } catch (IOException e) {
            throw new DataException("Không cất được biên nhận vào " + file + ": " + e.getMessage(), e);
        }
    }

    /** Dòng ghi dở vì mất điện thì bỏ qua: giao dịch đó lấy lại được từ lịch sử trên thẻ. */
    List<Item> items() {
        if (Files.notExists(file)) {
            return List.of();
        }
        List<Item> items = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(file)) {
                String[] p = line.split(";");
                if (p.length == 5 && p[4].length() == 3 * 128 - 1) {
                    items.add(new Item(Long.parseLong(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                            Codec.unhex(p[3]), Codec.unhex(p[4])));
                }
            }
            return items;
        } catch (IOException e) {
            throw new DataException("Không đọc được " + file + ": " + e.getMessage(), e);
        }
    }

    void clear() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new DataException("Không xóa được " + file + ": " + e.getMessage(), e);
        }
    }
}
