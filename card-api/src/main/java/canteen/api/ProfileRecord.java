package canteen.api;

import java.time.LocalDate;

/** Hồ sơ chủ thẻ: 112 byte cố định (7 khối AES), 9 byte cuối để dự phòng. */
public record ProfileRecord(String studentId, String fullName, LocalDate birthDate, String className,
                            String faculty, String phone, Type type, LocalDate expiry) {

    public enum Type { STUDENT, STAFF }

    public static final int LENGTH = 112;
    static final int PHONE_LEN = 10;
    private static final int RESERVED = 9;

    public byte[] toBytes() {
        int year = birthDate.getYear();
        return Codec.concat(
                Codec.fixedText(studentId, 10, "Mã SV"),
                Codec.fixedText(fullName, 48, "Họ tên"),
                Codec.u2(year), new byte[] {(byte) birthDate.getMonthValue(), (byte) birthDate.getDayOfMonth()},
                Codec.fixedText(className, 12, "Lớp"),
                Codec.fixedText(faculty, 16, "Khoa"),
                Codec.fixedText(phone, PHONE_LEN, "SĐT"),
                new byte[] {(byte) (type == Type.STUDENT ? 1 : 2)},
                Codec.u2(Codec.toDays(expiry)),
                new byte[RESERVED]);
    }

    public static ProfileRecord parse(byte[] d) {
        if (d.length != LENGTH) {
            throw new IllegalArgumentException("Hồ sơ phải dài " + LENGTH + " byte, nhận " + d.length);
        }
        return new ProfileRecord(Codec.text(d, 0, 10), Codec.text(d, 10, 48),
                LocalDate.of(Codec.u2(d, 58), d[60], d[61]),
                Codec.text(d, 62, 12), Codec.text(d, 74, 16), Codec.text(d, 90, PHONE_LEN),
                d[100] == 1 ? Type.STUDENT : Type.STAFF, Codec.fromDays(Codec.u2(d, 101)));
    }
}
