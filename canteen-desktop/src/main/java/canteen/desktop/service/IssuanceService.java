package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.DataException;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.StaffRepo.Role;
import canteen.desktop.data.Student;
import canteen.desktop.data.StudentRepo;
import canteen.link.CardIssuer;
import canteen.link.CardSession;
import canteen.link.PinService;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

/** Phát hành thẻ: ghi sổ, ghi thẻ, rồi mới kích hoạt trong sổ. */
public final class IssuanceService {

    /**
     * @param moved  số dư đã chuyển từ thẻ cũ sang, nghìn đồng
     * @param toMove số dư ở thẻ cũ chưa chuyển được, làm nốt ở màn Nạp tiền
     */
    public record IssuedCard(String cardId, String puk, int moved, int toMove) { }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SecureRandom random = new SecureRandom();
    private final StudentRepo students;
    private final CardRepo cards;
    private final AuditRepo audit;
    private final SchoolKeys keys;
    private final Access access;
    private final MoneyService money;

    IssuanceService(Access access, StudentRepo students, CardRepo cards, MoneyService money, SchoolKeys keys) {
        this.students = students;
        this.cards = cards;
        this.access = access;
        this.money = money;
        audit = access.audit();
        this.keys = keys;
    }

    /**
     * Thứ tự chống mất dữ liệu: PUK vào CSDL trước khi thẻ có PUK, khóa công khai vào CSDL trước khi thẻ hoạt động.
     * Tắt máy ở bước nào cũng chỉ còn thẻ trắng, hoặc thẻ hoạt động mà CSDL đã biết đủ.
     */
    public IssuedCard issue(CardSession session, ProfileRecord profile, byte[] photo, char[] pin)
            throws CardOpException {
        access.require(Role.ADMIN);
        long id = cardIdAt(LocalDateTime.now(), random.nextInt(1000));
        char[] puk = randomDigits(Commands.PUK_LEN);
        try {
            students.save(Student.of(profile));
            cards.start(id, profile.studentId(), keys.sealPuk(id, puk), profile.expiry());
            boolean written = false;
            try {
                new CardIssuer(session).issue(cardIdBytes(id),
                        pin, puk, keys.publicKey(), profile, photo, key -> cards.saveKey(id, key));
                written = true;
            } finally {
                if (!written) {
                    cards.discardUnfinished(id);
                }
            }
            cards.activate(id, LocalDateTime.now());
            audit.add(AuditRepo.Action.ISSUE, id, "Phát hành cho " + profile.studentId());
            int old = cards.oldBalance(id);
            boolean moved = old > 0 && moveOldBalance(session, pin);
            return new IssuedCard(Long.toString(id), new String(puk), moved ? old : 0, moved ? 0 : old);
        } finally {
            Arrays.fill(pin, '0');
            Arrays.fill(puk, '0');
        }
    }

    /** Cấp lại thẻ: chuyển luôn số dư, tiện lúc chủ thẻ vừa đặt PIN. Hỏng ở đây thì thẻ mới vẫn dùng được. */
    private boolean moveOldBalance(CardSession session, char[] pin) {
        try {
            session.status();
            new PinService(session).verify(pin.clone());
            money.transferOldBalance(session);
            return true;
        } catch (CardOpException | DataException e) {
            try {
                new PinService(session).logout();
            } catch (CardOpException gone) {
                // Thẻ đã bị rút thì phiên PIN cũng đã mất
            }
            return false;
        }
    }

    /** Mã thẻ = giờ phát hành đến giây + 3 số ngẫu nhiên, nhìn mã là biết phát hành lúc nào. */
    static long cardIdAt(LocalDateTime now, int suffix) {
        return Long.parseLong(now.format(STAMP)) * 1000 + suffix;
    }

    /** Mã thẻ dạng 8 byte như ghi trên thẻ. */
    static byte[] cardIdBytes(long id) {
        return ByteBuffer.allocate(Commands.CARD_ID_LEN).putLong(id).array();
    }

    private char[] randomDigits(int length) {
        char[] digits = new char[length];
        for (int i = 0; i < length; i++) {
            digits[i] = (char) ('0' + random.nextInt(10));
        }
        return digits;
    }
}
