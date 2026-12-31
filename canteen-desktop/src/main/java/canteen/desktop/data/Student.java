package canteen.desktop.data;

import canteen.api.ProfileRecord;
import java.time.LocalDate;

/** Một dòng trong bảng students. Hạn thẻ không ở đây vì nó thuộc về từng thẻ. */
public record Student(String studentId, String fullName, LocalDate birthDate, String className, String faculty,
                      String phone, ProfileRecord.Type type) {

    public static Student of(ProfileRecord p) {
        return new Student(p.studentId(), p.fullName(), p.birthDate(), p.className(), p.faculty(), p.phone(), p.type());
    }
}
