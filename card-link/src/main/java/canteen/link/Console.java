package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.HostFrame;
import canteen.api.ProfileRecord;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.util.Arrays;

/**
 * Bảng điều khiển để thử thẻ bằng dòng lệnh, không cần giao diện.
 * Tham số: {@code sim [cổng]} (mặc định) hoặc {@code pcsc [tên đầu đọc]}.
 */
public final class Console {

    private static final String HELP = """
            Lệnh dùng được:
              khay                 xem các thẻ ảo (chỉ card-host)
              tao <tên>            tạo thẻ trắng mới (chỉ card-host)
              cam <tên>            cắm thẻ ảo vào đầu đọc (chỉ card-host)
              rut                  rút thẻ ra (chỉ card-host)
              ketnoi               cấp nguồn và chọn applet
              trangthai            GET_STATUS
              phathanh <số> <pin>  phát hành thẻ trắng với hồ sơ mẫu, ví dụ: phathanh 1001 123456
              pin <pin>            nhập PIN
              doipin <cũ> <mới>    đổi PIN
              mokhoa <puk> <pin>   mở khóa bằng PUK và đặt PIN mới
              hoso                 đọc hồ sơ (phải nhập PIN trước)
              sdt <số>             chủ thẻ đổi số điện thoại (phải nhập PIN trước)
              sodu                 số dư, hạn mức (phải nhập PIN trước); tiền tính bằng nghìn đồng
              nap <nghìn>          nạp tiền, ví dụ: nap 200 là 200.000 đ (phải nhập PIN trước)
              tra <nghìn>          trả tiền (phải nhập PIN trước)
              lichsu               10 giao dịch gần nhất ghi trên thẻ (phải nhập PIN trước)
              hanmuc <nghìn>       chủ thẻ tự hạ hạn mức mỗi ngày (phải nhập PIN trước)
              tho                  đọc thô EEPROM, không cần PIN: chỉ thấy dữ liệu đã mã hóa
              thatgia              hỏi thẻ một số ngẫu nhiên, kiểm chữ ký bằng khóa thẻ lưu lúc phát hành
              dangxuat             đóng phiên PIN
              vohieu               vô hiệu hóa thẻ bằng chữ ký của trường
              gui <hex>            gửi APDU thô, ví dụ: gui 80 10 00 00 00
              thoat""";

    private static final ProfileRecord SAMPLE = new ProfileRecord("CT070244", "Nguyễn Văn An",
            LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
            ProfileRecord.Type.STUDENT, LocalDate.of(2028, 9, 30));

    private final CardService service;
    private final PrintStream out;
    private final ApduLog log = new ApduLog();
    private final KeyPair schoolKeys;
    private CardSession session;
    /** Mã và khóa công khai của thẻ phát hành gần nhất; phần mềm chính lưu trong CSDL. */
    private byte[] issuedId;
    private RSAPublicKey issuedKey;

    Console(CardService service, PrintStream out) throws GeneralSecurityException {
        this.service = service;
        this.out = out;
        log.addListener(line -> out.println("   " + line));
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        schoolKeys = generator.generateKeyPair();
    }

    /** Chạy một dòng lệnh; trả về false khi người dùng muốn thoát. */
    boolean run(String line) {
        String[] words = line.trim().split("\\s+");
        try {
            switch (words[0]) {
                case "" -> { }
                case "thoat" -> {
                    return false;
                }
                case "khay" -> tray().cards().forEach(c ->
                        out.println("  " + c.name() + (c.inUse() ? "  (đang cắm)" : "")));
                case "tao" -> tray().createCard(argument(words, 1));
                case "cam" -> {
                    endSession();
                    tray().insert(argument(words, 1));
                }
                case "rut" -> {
                    endSession();
                    tray().eject();
                }
                case "ketnoi" -> {
                    endSession();
                    session();
                }
                case "trangthai" -> out.println(session().status());
                case "phathanh" -> issue(argument(words, 1), argument(words, 2));
                case "pin" -> {
                    new PinService(session()).verify(secret(words, 1));
                    out.println("PIN đúng.");
                }
                case "doipin" -> {
                    new PinService(session()).change(secret(words, 1), secret(words, 2));
                    out.println("Đã đổi PIN, hãy nhập lại bằng PIN mới.");
                }
                case "mokhoa" -> {
                    new PinService(session()).unblock(secret(words, 1), secret(words, 2));
                    out.println("Đã mở khóa, hãy nhập PIN mới.");
                }
                case "hoso" -> {
                    ProfileService.CardHolder holder = new ProfileService(session()).read();
                    out.println(holder.profile());
                    out.println("Ảnh: " + holder.photo().length + " byte");
                }
                case "sdt" -> {
                    new ProfileService(session()).setPhone(argument(words, 1));
                    out.println("Đã đổi số điện thoại.");
                }
                case "sodu" -> out.println(new WalletService(session()).state());
                case "nap" -> {
                    int counter = session().status().counter();
                    out.println("Số dư mới: " + new WalletService(session()).topUp(issuedId(), issuedKey, number(words),
                            LocalDate.now(), counter, SchoolSigner.with(schoolKeys.getPrivate())).balance());
                }
                case "tra" -> out.println("Số dư mới: " + new WalletService(session()).pay(issuedId(), issuedKey,
                        number(words), LocalDate.now()).balance());
                case "lichsu" -> new WalletService(session()).history().forEach(out::println);
                case "hanmuc" -> {
                    new WalletService(session()).lowerLimit(number(words));
                    out.println("Đã đổi hạn mức.");
                }
                case "tho" -> out.println(Codec.hex(new ProfileService(session()).readRawProfile()));
                case "thatgia" -> authenticate();
                case "dangxuat" -> new PinService(session()).logout();
                case "vohieu" -> {
                    new CardIssuer(session()).terminate(SchoolSigner.with(schoolKeys.getPrivate()));
                    out.println("Thẻ đã bị vô hiệu vĩnh viễn.");
                }
                case "gui" -> session().send(Commands.raw(Codec.unhex(line.trim().substring(3))));
                default -> out.println(HELP);
            }
        } catch (CardOpException e) {
            out.println("LỖI: " + e.getMessage());
            if (e.kind() == Kind.DISCONNECTED) {
                session = null;
            }
        } catch (NumberFormatException e) {
            out.println("Nhập sai: cần một số nguyên dương");
        } catch (IllegalArgumentException e) {
            out.println("Nhập sai: " + e.getMessage());
        }
        return true;
    }

    private void authenticate() throws CardOpException {
        out.println(CardAuthenticator.holdsKey(session(), issuedId(), issuedKey) ? "Đúng là thẻ vừa phát hành."
                : "KHÔNG phải thẻ vừa phát hành.");
    }

    private byte[] issuedId() {
        if (issuedKey == null) {
            throw new IllegalArgumentException("chưa có khóa để so: hãy phát hành một thẻ trong lần chạy này trước");
        }
        return issuedId;
    }

    private static int number(String[] words) {
        return Integer.parseInt(argument(words, 1));
    }

    private void issue(String number, String pin) throws CardOpException {
        byte[] cardId = new byte[Commands.CARD_ID_LEN];
        long id = Long.parseUnsignedLong(number);
        for (int i = cardId.length - 1; i >= 0; i--, id >>>= 8) {
            cardId[i] = (byte) id;
        }
        char[] puk = randomDigits(Commands.PUK_LEN);
        issuedKey = new CardIssuer(session()).issue(cardId, pin.toCharArray(), puk,
                (RSAPublicKey) schoolKeys.getPublic(), SAMPLE, new byte[0], key -> { });
        issuedId = cardId;
        out.println("Đã phát hành. PUK (ghi lại, chỉ hiện một lần): " + new String(puk));
        out.println("Khóa công khai của thẻ: " + issuedKey.getModulus().toString(16).substring(0, 32) + "...");
    }

    private static char[] randomDigits(int length) {
        return new SecureRandom().ints(length, '0', '9' + 1)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString().toCharArray();
    }

    private SimCardService tray() {
        if (service instanceof SimCardService sim) {
            return sim;
        }
        throw new IllegalArgumentException("lệnh này chỉ dùng với card-host");
    }

    private CardSession session() throws CardOpException {
        if (session == null) {
            session = CardSession.open(service, log);
        }
        return session;
    }

    private void endSession() {
        if (session != null) {
            session.close();
            session = null;
        }
    }

    private static String argument(String[] words, int index) {
        if (words.length <= index) {
            throw new IllegalArgumentException("thiếu tham số, gõ 'giup' để xem cách dùng");
        }
        return words[index];
    }

    private static char[] secret(String[] words, int index) {
        return argument(words, index).toCharArray();
    }

    private static CardService choose(String[] args) throws CardOpException {
        if (args.length > 0 && args[0].equals("pcsc")) {
            return PcscCardService.open(String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
        }
        return new SimCardService(args.length > 1 ? Integer.parseInt(args[1]) : HostFrame.DEFAULT_PORT);
    }

    public static void main(String[] args) throws GeneralSecurityException, IOException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        try (CardService service = choose(args)) {
            Console console = new Console(service, out);
            out.println("Đã mở: " + service.name());
            out.println("Khóa trường ở đây chỉ để thử, sinh mới mỗi lần chạy: 'vohieu' chỉ có tác dụng với thẻ"
                    + " phát hành trong lần chạy này.");
            out.println(HELP);
            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            String line;
            do {
                out.print("> ");
                out.flush();
                line = in.readLine();
            } while (line != null && console.run(line));
            console.endSession();
        } catch (CardOpException e) {
            out.println("LỖI: " + e.getMessage());
        }
    }
}
