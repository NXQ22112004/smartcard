package canteen.desktop.data;

import canteen.api.ProfileRecord;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Bảng students: sinh viên và cán bộ. */
public final class StudentRepo {

    private static final String COLUMNS = "student_id, full_name, dob, class_code, faculty, phone, type";

    private final Database db;

    public StudentRepo(Database db) {
        this.db = db;
    }

    public List<Student> all() {
        return db.query("SELECT " + COLUMNS + " FROM students ORDER BY student_id", StudentRepo::read);
    }

    public Optional<Student> find(String studentId) {
        return db.query("SELECT " + COLUMNS + " FROM students WHERE student_id = ?", StudentRepo::read, studentId)
                .stream().findFirst();
    }

    /** Có rồi thì cập nhật, chưa có thì thêm. */
    public void save(Student s) {
        db.transaction(() -> {
            if (find(s.studentId()).isPresent()) {
                db.update("UPDATE students SET full_name = ?, dob = ?, class_code = ?, faculty = ?, phone = ?, type = ?"
                                + " WHERE student_id = ?",
                        s.fullName(), s.birthDate(), s.className(), s.faculty(), s.phone(), s.type().name(), s.studentId());
            } else {
                db.update("INSERT INTO students (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?)",
                        s.studentId(), s.fullName(), s.birthDate(), s.className(), s.faculty(), s.phone(), s.type().name());
            }
        });
    }

    /** Vài người mẫu để demo, chỉ thêm khi bảng còn trống. */
    public void addSamplesIfEmpty() {
        if (all().isEmpty()) {
            save(new Student("CT070244", "Nguyễn Văn An", LocalDate.of(2004, 11, 22), "CT7B", "CNTT", "0912345678",
                    ProfileRecord.Type.STUDENT));
            save(new Student("CT070118", "Trần Thị Bình", LocalDate.of(2004, 3, 8), "CT7A", "CNTT", "0355998877",
                    ProfileRecord.Type.STUDENT));
            save(new Student("AT180305", "Lê Quốc Cường", LocalDate.of(2003, 7, 15), "AT18C", "ATTT", "0987001122",
                    ProfileRecord.Type.STUDENT));
            save(new Student("DT060127", "Phạm Thu Dung", LocalDate.of(2003, 12, 1), "DT6A", "ĐTVT", "0366554433",
                    ProfileRecord.Type.STUDENT));
            save(new Student("CB0042", "Hoàng Minh Đức", LocalDate.of(1985, 5, 19), "Phòng QLSV", "Cán bộ", "0901112233",
                    ProfileRecord.Type.STAFF));
        }
    }

    private static Student read(ResultSet r) throws SQLException {
        return new Student(r.getString("student_id"), r.getString("full_name"), r.getObject("dob", LocalDate.class),
                r.getString("class_code"), r.getString("faculty"), r.getString("phone"),
                ProfileRecord.Type.valueOf(r.getString("type")));
    }
}
