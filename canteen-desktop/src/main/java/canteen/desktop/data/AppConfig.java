package canteen.desktop.data;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Properties;

/**
 * Thư mục dữ liệu và file cấu hình {@code can-tin.properties} trong đó.
 * Lần chạy đầu tự tạo, kèm mật khẩu ngẫu nhiên cho kho khóa: không có mật khẩu nào nằm trong mã nguồn.
 */
public record AppConfig(Path folder, String dbUrl, String dbUser, String dbPassword, String keystorePassword) {

    public static final String FILE = "can-tin.properties";

    private static final String TEMPLATE = """
            # Cấu hình phần mềm thẻ căn tin. Sửa xong thì đóng rồi mở lại phần mềm.

            # Để trống db.url: dùng CSDL H2 nằm ngay trong thư mục này, không phải cài gì.
            # Dùng MySQL 8 thì điền, ví dụ:
            # db.url=jdbc:mysql://localhost:3306/can_tin?createDatabaseIfNotExist=true&allowPublicKeyRetrieval=true
            db.url=
            db.user=
            db.password=

            # Mật khẩu của school.p12, nơi giữ khóa của trường.
            # Mất file đó hoặc mất mật khẩu này thì không sửa hồ sơ, không vô hiệu được thẻ đã phát hành.
            keystore.password=%s
            """;

    public static AppConfig load(Path folder) {
        Path file = folder.resolve(FILE);
        try {
            Files.createDirectories(folder);
            if (Files.notExists(file)) {
                Files.writeString(file, TEMPLATE.formatted(randomPassword()));
            }
            Properties p = new Properties();
            try (Reader in = Files.newBufferedReader(file)) {
                p.load(in);
            }
            String url = p.getProperty("db.url", "").strip();
            return new AppConfig(folder, url, p.getProperty("db.user", ""), p.getProperty("db.password", ""),
                    p.getProperty("keystore.password", ""));
        } catch (IOException e) {
            throw new DataException("Không đọc được cấu hình " + file + ": " + e.getMessage(), e);
        }
    }

    public boolean embedded() {
        return dbUrl.isEmpty();
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        return new SecureRandom().ints(24, 0, alphabet.length())
                .collect(StringBuilder::new, (b, i) -> b.append(alphabet.charAt(i)), StringBuilder::append).toString();
    }
}
