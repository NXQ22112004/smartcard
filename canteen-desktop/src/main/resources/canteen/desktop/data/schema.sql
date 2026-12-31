-- Chạy được trên cả H2 (chế độ MySQL) lẫn MySQL 8. Bảng đã có thì giữ nguyên.
-- Ví tiền, món ăn, giao dịch thuộc đợt 3.

CREATE TABLE IF NOT EXISTS students (
    student_id  VARCHAR(10) NOT NULL PRIMARY KEY,
    full_name   VARCHAR(48) NOT NULL,
    dob         DATE        NOT NULL,
    class_code  VARCHAR(12) NOT NULL,
    faculty     VARCHAR(16) NOT NULL,
    phone       VARCHAR(10) NOT NULL,
    type        VARCHAR(8)  NOT NULL
) DEFAULT CHARSET = utf8mb4;

-- public_key: để kiểm thẻ thật hay giả. UNIQUE vì hai thẻ không bao giờ được trùng khóa.
-- puk_enc: PUK đã mã hóa AES-GCM bằng khóa trong school.p12, không phải bản rõ.
CREATE TABLE IF NOT EXISTS cards (
    card_id      BIGINT      NOT NULL PRIMARY KEY,
    student_id   VARCHAR(10) NOT NULL,
    status       VARCHAR(10) NOT NULL,
    public_key   VARBINARY(200) UNIQUE,
    puk_enc      VARBINARY(64) NOT NULL,
    issued_at    DATETIME,
    expires_at   DATE        NOT NULL,
    last_counter INT         NOT NULL,
    CONSTRAINT fk_cards_student FOREIGN KEY (student_id) REFERENCES students (student_id)
) DEFAULT CHARSET = utf8mb4;

-- Màn đăng nhập làm ở đợt 3.
CREATE TABLE IF NOT EXISTS staff (
    id            INT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(30) NOT NULL UNIQUE,
    password_hash CHAR(60)    NOT NULL,
    role          VARCHAR(10) NOT NULL
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS audit_log (
    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    staff_id   INT,
    action     VARCHAR(20) NOT NULL,
    card_id    BIGINT,
    detail     VARCHAR(200) NOT NULL,
    created_at DATETIME    NOT NULL,
    CONSTRAINT fk_audit_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
) DEFAULT CHARSET = utf8mb4;
