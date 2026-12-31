package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.SchoolKeys;
import canteen.desktop.data.Student;
import canteen.desktop.data.StudentRepo;
import canteen.link.CardIssuer;
import canteen.link.CardSession;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

/** Phát hành thẻ: ghi sổ, ghi thẻ, rồi mới kích hoạt trong sổ. */
public final class IssuanceService {

    public record IssuedCard(String cardId, String puk) { }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SecureRandom random = new SecureRandom();
    private final StudentRepo students;
    private final CardRepo cards;
    private final AuditRepo audit;
    private final SchoolKeys keys;

    IssuanceService(StudentRepo students, CardRepo cards, AuditRepo audit, SchoolKeys keys) {
        this.students = students;
        this.cards = cards;
        this.audit = audit;
        this.keys = keys;
    }

    /**
     * Thứ tự chống mất dữ liệu: PUK vào CSDL trước khi thẻ có PUK, khóa công khai vào CSDL trước khi thẻ hoạt động.
     * Tắt máy ở bước nào cũng chỉ còn thẻ trắng, hoặc thẻ hoạt động mà CSDL đã biết đủ.
     */
    public IssuedCard issue(CardSession session, ProfileRecord profile, byte[] photo, char[] pin)
            throws CardOpException {
        long id = nextCardId(LocalDateTime.now());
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
            return new IssuedCard(Long.toString(id), new String(puk));
        } finally {
            Arrays.fill(pin, '0');
            Arrays.fill(puk, '0');
        }
    }

    /** Mã thẻ = giờ phát hành đến giây + 3 số ngẫu nhiên, nhìn mã là biết phát hành lúc nào. */
    long nextCardId(LocalDateTime now) {
        return Long.parseLong(now.format(STAMP)) * 1000 + random.nextInt(1000);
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
