package canteen.link;

import canteen.api.CardOpException;
import canteen.api.CardOpException.Kind;
import canteen.api.Commands;
import canteen.api.ProfileRecord;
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
            ProfileRecord profile = parse(session.send(Commands.readProfile()));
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
