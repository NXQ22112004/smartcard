-- Chạy được trên cả H2 (chế độ MySQL) lẫn MySQL 8. Bảng đã có thì giữ nguyên.
-- Mọi số tiền tính bằng nghìn đồng, giống trên thẻ.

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
    last_balance INT         NOT NULL DEFAULT 0,
    CONSTRAINT fk_cards_student FOREIGN KEY (student_id) REFERENCES students (student_id)
) DEFAULT CHARSET = utf8mb4;

-- Không có tài khoản mặc định: lần chạy đầu, phần mềm bắt tạo tài khoản quản trị.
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

-- Sổ cái. Ghi PENDING trước khi gửi lệnh xuống thẻ, có biên nhận mới thành CONFIRMED.
-- expected_counter: counter thẻ sẽ có nếu giao dịch thành công, để lần cắm sau biết nó đã xảy ra chưa.
-- card_counter để NULL cho đến khi CONFIRMED, nên giao dịch hỏng không chặn giao dịch kế tiếp.
-- signature NULL ở dòng CONFIRMED: mất biên nhận, lấy lại từ lịch sử trên thẻ.
CREATE TABLE IF NOT EXISTS transactions (
    id               BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
    card_id          BIGINT      NOT NULL,
    type             VARCHAR(10) NOT NULL,
    amount           INT         NOT NULL,
    status           VARCHAR(10) NOT NULL,
    expected_counter INT         NOT NULL,
    card_counter     INT,
    balance_after    INT,
    tx_day           DATE        NOT NULL,
    nonce            VARBINARY(8),
    signature        VARBINARY(128),
    staff_id         INT,
    created_at       DATETIME    NOT NULL,
    CONSTRAINT uk_tx_counter UNIQUE (card_id, card_counter),
    CONSTRAINT fk_tx_card FOREIGN KEY (card_id) REFERENCES cards (card_id),
    CONSTRAINT fk_tx_staff FOREIGN KEY (staff_id) REFERENCES staff (id)
) DEFAULT CHARSET = utf8mb4;

-- Món không xóa, chỉ đánh dấu hết, để hóa đơn cũ luôn tra được.
CREATE TABLE IF NOT EXISTS menu_items (
    id        INT         NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name      VARCHAR(40) NOT NULL UNIQUE,
    price     INT         NOT NULL,
    category  VARCHAR(20) NOT NULL,
    available BOOLEAN     NOT NULL
) DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS orders (
    id             BIGINT   NOT NULL AUTO_INCREMENT PRIMARY KEY,
    transaction_id BIGINT   NOT NULL UNIQUE,
    cashier_id     INT      NOT NULL,
    total          INT      NOT NULL,
    created_at     DATETIME NOT NULL,
    CONSTRAINT fk_orders_tx FOREIGN KEY (transaction_id) REFERENCES transactions (id),
    CONSTRAINT fk_orders_staff FOREIGN KEY (cashier_id) REFERENCES staff (id)
) DEFAULT CHARSET = utf8mb4;

-- unit_price chép lại lúc bán: sau này đổi giá món thì hóa đơn cũ không đổi.
CREATE TABLE IF NOT EXISTS order_items (
    order_id   BIGINT NOT NULL,
    item_id    INT    NOT NULL,
    qty        INT    NOT NULL,
    unit_price INT    NOT NULL,
    PRIMARY KEY (order_id, item_id),
    CONSTRAINT fk_items_order FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT fk_items_menu FOREIGN KEY (item_id) REFERENCES menu_items (id)
) DEFAULT CHARSET = utf8mb4;
