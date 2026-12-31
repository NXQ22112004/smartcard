package canteen.desktop.data;

import canteen.link.SchoolSigner;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Kho khóa {@code school.p12} (PKCS#12, có mật khẩu), chỉ nằm ở máy quản trị. Trong đó có:
 * cặp khóa RSA để trường ký lệnh cho thẻ, và khóa AES để cất PUK trong CSDL.
 */
public final class SchoolKeys {

    public static final String FILE = "school.p12";

    private static final String RSA_ALIAS = "school";
    private static final String PUK_ALIAS = "puk";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final RSAPublicKey publicKey;
    private final PrivateKey privateKey;
    private final SecretKey pukKey;
    private final SecureRandom random = new SecureRandom();

    private SchoolKeys(KeyStore store, char[] password) throws GeneralSecurityException {
        publicKey = (RSAPublicKey) store.getCertificate(RSA_ALIAS).getPublicKey();
        privateKey = (PrivateKey) store.getKey(RSA_ALIAS, password);
        pukKey = (SecretKey) store.getKey(PUK_ALIAS, password);
    }

    /** Mở kho khóa; chưa có thì tạo. Đã có mà mở không được thì báo lỗi, không bao giờ ghi đè. */
    public static SchoolKeys open(Path folder, String keystorePassword) {
        Path file = folder.resolve(FILE);
        char[] password = keystorePassword.toCharArray();
        try {
            if (Files.notExists(file)) {
                create(folder, file, keystorePassword);
            }
            return new SchoolKeys(read(file, password), password);
        } catch (IOException | GeneralSecurityException | NullPointerException e) {
            throw new DataException("Không mở được kho khóa " + file + ". Kiểm tra keystore.password trong "
                    + AppConfig.FILE + ". (" + e.getMessage() + ")", e);
        }
    }

    public RSAPublicKey publicKey() {
        return publicKey;
    }

    public SchoolSigner signer() {
        return SchoolSigner.with(privateKey);
    }

    // ---- PUK ----

    /** PUK thành: IV 12 | bản mã | tem kiểm tra 16. Gắn với mã thẻ: chép sang dòng khác là mở không ra. */
    public byte[] sealPuk(long cardId, char[] puk) {
        byte[] iv = new byte[IV_LEN];
        random.nextBytes(iv);
        ByteBuffer plain = StandardCharsets.US_ASCII.encode(CharBuffer.wrap(puk));
        try {
            byte[] sealed = gcm(Cipher.ENCRYPT_MODE, iv, cardId).doFinal(plain.array(), 0, plain.limit());
            return ByteBuffer.allocate(IV_LEN + sealed.length).put(iv).put(sealed).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);   // mọi JDK đều có AES-GCM
        } finally {
            Arrays.fill(plain.array(), (byte) 0);
        }
    }

    public char[] openPuk(long cardId, byte[] sealed) {
        try {
            byte[] plain = gcm(Cipher.DECRYPT_MODE, Arrays.copyOf(sealed, IV_LEN), cardId)
                    .doFinal(sealed, IV_LEN, sealed.length - IV_LEN);
            char[] puk = new char[plain.length];
            for (int i = 0; i < plain.length; i++) {
                puk[i] = (char) plain[i];
                plain[i] = 0;
            }
            return puk;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new DataException("Không mở được PUK: dữ liệu trong CSDL bị sửa, hoặc " + FILE
                    + " không phải kho khóa lúc phát hành thẻ", e);
        }
    }

    private Cipher gcm(int mode, byte[] iv, long cardId) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, pukKey, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(ByteBuffer.allocate(Long.BYTES).putLong(cardId).array());
        return cipher;
    }

    // ---- Tạo kho khóa ----

    private static KeyStore read(Path file, char[] password) throws IOException, GeneralSecurityException {
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(file)) {
            store.load(in, password);
        }
        return store;
    }

    /** Làm trên file tạm rồi mới đổi tên: tắt máy giữa chừng không để lại kho khóa dở dang. */
    private static void create(Path folder, Path file, String password) throws IOException, GeneralSecurityException {
        Path draft = folder.resolve(FILE + ".moi");
        Files.deleteIfExists(draft);
        runKeytool(folder, draft.getFileName().toString(), password);

        KeyStore store = read(draft, password.toCharArray());
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        store.setKeyEntry(PUK_ALIAS, generator.generateKey(), password.toCharArray(), null);
        try (OutputStream out = Files.newOutputStream(draft)) {
            store.store(out, password.toCharArray());
        }
        Files.move(draft, file, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * keytool đi kèm mọi bản Java. Chạy ngay trong thư mục dữ liệu với tên file ngắn để đường dẫn có dấu
     * tiếng Việt không gây lỗi; mật khẩu đi qua biến môi trường nên không lộ trong danh sách tiến trình.
     */
    private static void runKeytool(Path folder, String fileName, String password) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", RSA_ALIAS, "-keyalg", "RSA", "-keysize", "1024", "-validity", "3650",
                "-dname", "CN=The can tin truong", "-storetype", "PKCS12", "-keystore", fileName,
                "-storepass:env", "CANTEEN_STORE_PASSWORD");
        builder.environment().put("CANTEEN_STORE_PASSWORD", password);
        Process keytool = builder.directory(folder.toFile()).redirectErrorStream(true).start();
        keytool.getOutputStream().close();
        String output = new String(keytool.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        try {
            if (keytool.waitFor() != 0) {
                throw new IOException("keytool báo lỗi: " + output);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Bị ngắt khi đang tạo kho khóa", e);
        }
    }
}
