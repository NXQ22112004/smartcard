package canteen.desktop.service;

import canteen.api.CardOpException;
import canteen.api.CardState;
import canteen.api.CardStatus;
import canteen.desktop.data.AuditRepo;
import canteen.desktop.data.CardRepo;
import canteen.desktop.data.CardRow;
import canteen.desktop.data.DataException;
import canteen.desktop.service.Verdict.Kind;
import canteen.link.CardAuthenticator;
import canteen.link.CardSession;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Kiểm thẻ mỗi lần cắm vào: có trong sổ của trường không, có giữ đúng khóa riêng không, còn dùng được không. */
public final class CardAuthService implements CardDesk.Gate {

    private final CardRepo cards;
    private final AuditRepo audit;

    CardAuthService(CardRepo cards, AuditRepo audit) {
        this.cards = cards;
        this.audit = audit;
    }

    @Override
    public Verdict check(CardSession session) throws CardOpException {
        CardStatus card = session.lastStatus();
        if (card.state() == CardState.BLANK) {
            return new Verdict(Kind.BLANK, "Thẻ trắng, sẵn sàng phát hành");
        }
        if (card.state() == CardState.TERMINATED) {
            return new Verdict(Kind.TERMINATED, "Thẻ này đã bị vô hiệu vĩnh viễn");
        }
        try {
            return check(session, Long.parseUnsignedLong(card.cardId(), 16));
        } catch (DataException e) {
            return new Verdict(Kind.UNCHECKED, "Chưa kiểm được thẻ vì CSDL lỗi. " + e.getMessage());
        }
    }

    private Verdict check(CardSession session, long cardId) throws CardOpException {
        CardRow row = cards.find(cardId).orElse(null);
        if (row == null || row.publicKey() == null) {
            return new Verdict(Kind.UNKNOWN, "Trường không cấp thẻ nào có mã " + Long.toUnsignedString(cardId));
        }
        if (!CardAuthenticator.holdsKey(session, IssuanceService.cardIdBytes(cardId), row.publicKey())) {
            audit.add(AuditRepo.Action.FORGED_CARD, cardId, "Chữ ký của thẻ không khớp khóa công khai đã lưu");
            return new Verdict(Kind.FORGED, "Thẻ giả: mang mã " + cardId + " của " + row.fullName()
                    + " nhưng không có khóa riêng của thẻ thật");
        }
        return switch (row.status()) {
            case LOST -> new Verdict(Kind.LOST, "Thẻ này đã được báo mất. Hãy giữ thẻ và báo phòng quản lý.");
            case REPLACED -> new Verdict(Kind.REPLACED, row.fullName() + " đã được cấp thẻ mới, thẻ này không dùng nữa");
            case PENDING -> {
                // Thẻ ghi xong nhưng lần trước phần mềm tắt trước khi kịp ghi sổ
                cards.activate(cardId, LocalDateTime.now());
                yield usable(row);
            }
            // Sổ ghi vô hiệu mà chip còn chạy: lệnh vô hiệu chưa tới được thẻ
            case TERMINATED -> new Verdict(Kind.REPLACED, "Trường đã hủy thẻ này");
            case ACTIVE -> usable(row);
        };
    }

    private static Verdict usable(CardRow row) {
        return row.expiry().isBefore(LocalDate.now())
                ? new Verdict(Kind.EXPIRED, "Thẻ thật nhưng đã hết hạn ngày " + row.expiry().format(ProfileForm.DATE))
                : new Verdict(Kind.GENUINE, "Thẻ thật của " + row.fullName());
    }
}
