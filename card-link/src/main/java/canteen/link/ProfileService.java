package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.CardStatus;
import canteen.api.Codec;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
import canteen.api.SignedMessages;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/** Ghi và đọc hồ sơ, ảnh trên thẻ (mảng 3, phía máy tính). */
public final class ProfileService {

    /** {@code photo}: ảnh JPEG, mảng rỗng nếu thẻ không có ảnh. */
    public record CardHolder(ProfileRecord profile, byte[] photo) { }

    private final CardSession session;

    public ProfileService(CardSession session) {
        this.session = session;
    }

    /** Đọc hồ sơ và ảnh; phải nhập PIN trước, chưa nhập thì thẻ từ chối (PIN_REQUIRED). */
    public CardHolder read() throws CardOpException {
        return session.exclusive(() -> {
            ProfileRecord profile = readProfile();
            int length = session.status().photoLength();
            ByteArrayOutputStream photo = new ByteArrayOutputStream(length);
            for (int block = 0; photo.size() < length; block++) {
                byte[] part = session.send(Commands.readPhotoBlock(block));
                if (part.length == 0) {
                    throw new CardOpException(Kind.INCOMPATIBLE, "Thẻ trả thiếu dữ liệu ảnh");
                }
                photo.writeBytes(part);
            }
            return new CardHolder(profile, photo.toByteArray());
        });
    }

    /** Chỉ hồ sơ, không đọc ảnh. Phải nhập PIN trước. */
    public ProfileRecord readProfile() throws CardOpException {
        return parse(session.send(Commands.readProfile()));
    }

    /** Chủ thẻ tự sửa số điện thoại, chỉ cần PIN. */
    public void setPhone(String phone) throws CardOpException {
        session.send(Commands.setPhone(phone));
    }

    /** Trường sửa hồ sơ: cần PIN của chủ thẻ và chữ ký của trường gắn với đúng thẻ này, đúng counter này. */
    public void update(ProfileRecord profile, SchoolSigner school) throws CardOpException {
        session.exclusive(() -> {
            CardStatus card = session.status();
            byte[] message = SignedMessages.updateProfile(Codec.unhex(card.cardId()), card.counter(), profile);
            return session.send(Commands.writeProfile(profile, school.sign(message)));
        });
    }

    /** Chỉ để demo: 128 byte hồ sơ đúng như đang nằm trong EEPROM. Không cần PIN. */
    public byte[] readRawProfile() throws CardOpException {
        return session.send(Commands.readRawProfile());
    }

    /** Chỉ để demo: khối ảnh đầu tiên đúng như đang nằm trong EEPROM; thẻ không có ảnh thì mảng rỗng. */
    public byte[] readRawPhotoStart() throws CardOpException {
        return session.status().photoLength() == 0 ? new byte[0] : session.send(Commands.readRawPhotoBlock(0));
    }

    /** Chỉ ghi được lúc phát hành, khi thẻ còn trắng. */
    void write(ProfileRecord profile, byte[] photo) throws CardOpException {
        session.send(Commands.writeProfile(profile));
        if (photo.length == 0) {
            return;
        }
        for (int from = 0, block = 0; from < photo.length; from += Commands.PHOTO_BLOCK, block++) {
            int size = Math.min(Commands.PHOTO_BLOCK, photo.length - from);
            int padded = (size + 15) / 16 * 16;
            session.send(Commands.writePhotoBlock(block, Arrays.copyOfRange(photo, from, from + padded)));
        }
        session.send(Commands.commitPhoto(photo.length));
    }

    private static ProfileRecord parse(byte[] data) throws CardOpException {
        try {
            return ProfileRecord.parse(data);
        } catch (RuntimeException e) {   // ngày tháng vô lý, sai độ dài
            throw new CardOpException(Kind.INCOMPATIBLE, "Hồ sơ trên thẻ không đọc được", e);
        }
    }
}
