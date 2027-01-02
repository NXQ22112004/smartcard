package canteen.desktop.service;

import canteen.api.Codec;
import canteen.api.ProfileRecord;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;

/** Thông tin gõ trên màn phát hành. Sai ở đâu báo ở đó, bằng câu người dùng hiểu được. */
public record ProfileForm(String studentId, String fullName, String birthDate, String className,
                          String faculty, String phone, ProfileRecord.Type type, String expiry) {

    /** Các khoa gợi ý trong ô chọn; ô này vẫn gõ được khoa khác. */
    public static final List<String> FACULTIES = List.of("CNTT", "ATTT", "ĐTVT");
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    /** Nhận cả 5/9/2004 lẫn 05/09/2004, từ chối ngày không có thật như 31/02. */
    private static final DateTimeFormatter TYPED =
            DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static final LocalDate LAST_DAY = Codec.fromDays(Codec.SHORT_MAX);

    /** @throws IllegalArgumentException kèm câu báo lỗi */
    public ProfileRecord toRecord(LocalDate today) {
        String id = required(studentId, "Mã SV").toUpperCase(Locale.ROOT);
        check(id.matches("[A-Z0-9]{1,10}"), "Mã SV chỉ gồm chữ không dấu và số, tối đa 10 ký tự");
        String number = phoneNumber(phone);
        LocalDate born = date(birthDate, "Ngày sinh");
        check(born.isBefore(today) && born.getYear() >= 1900, "Ngày sinh không hợp lý");
        LocalDate end = date(expiry, "Hạn thẻ");
        check(end.isAfter(today), "Hạn thẻ phải sau hôm nay");
        check(!end.isAfter(LAST_DAY), "Hạn thẻ muộn nhất là " + LAST_DAY.format(DATE));
        ProfileRecord record = new ProfileRecord(id, required(fullName, "Họ tên").replaceAll("\\s+", " "), born,
                required(className, "Lớp"), required(faculty, "Khoa"), number, type, end);
        record.toBytes();   // chữ dài quá ô trên thẻ thì báo ngay tại đây
        return record;
    }

    /** Bỏ dấu cách, dấu chấm người dùng hay gõ. */
    public static String phoneNumber(String typed) {
        String number = required(typed, "SĐT").replaceAll("[ .]", "");
        check(number.matches("0\\d{9}"), "SĐT phải có 10 chữ số và bắt đầu bằng 0");
        return number;
    }

    private static String required(String text, String what) {
        check(text != null && !text.isBlank(), "Chưa nhập " + what);
        return text.strip();
    }

    private static LocalDate date(String text, String what) {
        try {
            return LocalDate.parse(required(text, what), TYPED);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(what + " phải có dạng ngày/tháng/năm, ví dụ 05/09/2004");
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}
