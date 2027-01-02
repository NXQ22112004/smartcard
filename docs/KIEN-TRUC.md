# Sản phẩm hoạt động thế nào

Bảng lệnh và bố cục từng byte nằm ở [APDU.md](APDU.md). File này giải thích cách các phần phối hợp với nhau.

## 1. Các phần của sản phẩm

```mermaid
flowchart LR
    UI[canteen-desktop<br/>màn hình và nghiệp vụ] --> LINK[card-link<br/>kết nối thẻ]
    UI --> DB[(CSDL<br/>H2 hoặc MySQL)]
    UI --> KEY[school.p12<br/>khóa của trường]
    LINK --> API[card-api<br/>bảng APDU bằng code]
    LINK -->|socket 9026| HOST[card-host<br/>thẻ ảo jCardSim]
    LINK -->|PC/SC| REAL[JCIDE, đầu đọc thật]
    HOST --> APPLET[CanteenApplet]
    REAL --> APPLET
```

Cùng một file applet chạy trong cả hai đường. Phần mềm không biết mình đang nói chuyện với thẻ ảo hay thẻ thật.

| Chức năng | Phần trên thẻ | Phần trên máy tính |
|---|---|---|
| F1 Phát hành thẻ | ISSUE_INIT, SET_SCHOOL_KEY, GET_PUBLIC_KEY, WRITE_DATA, ISSUE_FINISH | `IssuanceService`, màn **Phát hành thẻ** |
| F2 PIN và giới hạn lần sai | VERIFY_PIN, LOGOUT | `PinGate`: một khung nhập PIN dùng chung cho mọi màn |
| F3 Đổi PIN | CHANGE_PIN chỉ bọc lại khóa | màn **Đổi PIN** |
| F4 Mở khóa bằng PUK | UNBLOCK_PIN | PUK mã hóa AES-GCM trong CSDL, màn **Mở khóa bằng PUK** |
| F5 Mã hóa dữ liệu trên thẻ | SHA-256, AES-128-CBC; READ_RAW để chứng minh | màn **Thử tấn công thẻ** |
| F6 Xem và cập nhật thông tin | READ_DATA, WRITE_DATA có chữ ký trường, SET_PHONE | `HolderService`, màn **Hồ sơ trên thẻ**, **Sửa hồ sơ** |
| F7 Nhận ra thẻ giả | INTERNAL_AUTH, khóa riêng RSA sinh trên thẻ | `CardAuthService`, `CardDesk` |
| F8 Nạp tiền | TOPUP: PIN, chữ ký trường, đúng counter | `MoneyService.topUp`, màn **Nạp tiền, hạn mức** |
| F9 Thanh toán, biên nhận ký số | PAY: PIN, số dư, hạn mức; ký biên nhận | `MoneyService.pay`, màn **Bán hàng** |
| F10 Số dư, lịch sử | GET_BALANCE, GET_HISTORY | màn **Ví của tôi** |
| F11 Hạn mức mỗi ngày | SET_LIMIT: hạ chỉ cần PIN, nâng cần chữ ký trường | **Ví của tôi** để hạ, **Nạp tiền, hạn mức** để nâng |
| F12 Thực đơn, giỏ hàng, hóa đơn | – | màn **Bán hàng**, **Thực đơn** |
| F13 Báo mất, cấp lại, vô hiệu | TERMINATE có chữ ký trường, TOPUP | màn **Quản lý thẻ**, tiền tự chuyển sang thẻ mới |
| F14 Đối soát, báo cáo | counter, lịch sử | `Ledger`, `ReportService`, màn **Báo cáo**, xuất Excel |
| F15 Đăng nhập, phân quyền | – | `Access`, màn **Nhân viên** |

## 2. Vòng đời của thẻ

```mermaid
stateDiagram-v2
    [*] --> Trang
    Trang: 00 Chưa phát hành
    HoatDong: 01 Hoạt động
    KhoaPin: 02 Khóa PIN
    VoHieu: 03 Vô hiệu
    Trang --> HoatDong: ISSUE_FINISH (đủ khóa trường và hồ sơ)
    HoatDong --> KhoaPin: sai PIN 3 lần
    KhoaPin --> HoatDong: đúng PUK, đặt PIN mới
    HoatDong --> VoHieu: TERMINATE có chữ ký trường
    KhoaPin --> VoHieu: TERMINATE, hoặc sai PUK 5 lần
    HoatDong --> VoHieu: sai PUK 5 lần
```

### Phát hành: thứ tự ghi để không mất dữ liệu

```mermaid
sequenceDiagram
    participant DB as CSDL
    participant PM as Phần mềm
    participant The as Thẻ
    PM->>DB: thêm sinh viên, thêm thẻ PENDING kèm PUK đã mã hóa
    PM->>The: ISSUE_INIT (mã thẻ, PIN, PUK)
    Note over The: sinh khóa DEK và cặp khóa RSA
    PM->>The: SET_SCHOOL_KEY
    PM->>The: GET_PUBLIC_KEY
    PM->>The: WRITE_DATA hồ sơ, ảnh từng khối 240 byte, chốt ảnh
    PM->>DB: lưu khóa công khai của thẻ
    PM->>The: ISSUE_FINISH
    PM->>DB: ACTIVE, thẻ cũ của người đó thành REPLACED
```

Tắt máy trước ISSUE_FINISH: thẻ còn trắng, phát hành lại được. Tắt máy sau ISSUE_FINISH: lần cắm sau phần mềm thấy thẻ
thật mà sổ còn `PENDING` thì tự hoàn tất.

## 3. Khóa nào mở được cái gì

```mermaid
flowchart LR
    PIN[PIN + pinSalt] -->|SHA-256| K1[KEK_PIN]
    PUK[PUK + pukSalt] -->|SHA-256| K2[KEK_PUK]
    K1 -->|mở pinWrap| DEK[DEK, chỉ ở RAM]
    K2 -->|mở pukWrap| DEK
    DEK -->|AES-CBC| HS[hồ sơ]
    DEK -->|AES-CBC| ANH[ảnh]
    DEK -->|AES-CBC| VI[ví, lịch sử]
```

- **DEK** (khóa dữ liệu) là số ngẫu nhiên sinh trên thẻ. EEPROM không bao giờ chứa DEK bản rõ.
- **KEK** (khóa bọc khóa) tính lại từ PIN mỗi lần nhập, dùng xong xóa ngay.
- Đổi PIN: mở DEK bằng PIN cũ, bọc lại bằng PIN mới. Dữ liệu không phải mã hóa lại.
- PIN mới, salt mới, bản bọc mới ghi trong **một giao dịch**: rút thẻ đúng lúc đó cũng không lệch nhau.

| Khóa | Ở đâu | Dùng để |
|---|---|---|
| Khóa riêng của thẻ (RSA) | sinh trên thẻ, không bao giờ ra ngoài | chứng minh thẻ thật, ký biên nhận |
| Khóa công khai của thẻ | cột `cards.public_key` | kiểm chữ ký của thẻ |
| Khóa riêng của trường (RSA) | `school.p12` ở máy quản lý | ký lệnh nạp, sửa hồ sơ, nâng hạn mức, vô hiệu |
| Khóa công khai của trường | ghi vào thẻ lúc phát hành | thẻ kiểm lệnh của trường |
| Khóa AES cất PUK | `school.p12` | mã hóa PUK trong CSDL |

## 4. Kiểm thẻ mỗi lần cắm vào

```mermaid
sequenceDiagram
    participant DB as CSDL
    participant PM as Phần mềm
    participant The as Thẻ
    PM->>The: SELECT, GET_STATUS
    The-->>PM: mã thẻ
    PM->>DB: khóa công khai của mã thẻ này?
    DB-->>PM: khóa công khai, trạng thái, hạn
    PM->>The: INTERNAL_AUTH (16 byte ngẫu nhiên)
    Note over The: ký 'A' · mã thẻ · 16 byte bằng khóa riêng
    The-->>PM: chữ ký 128 byte
    alt chữ ký khớp
        PM->>PM: Thẻ thật, xét tiếp báo mất, hết hạn
    else không khớp
        PM->>DB: ghi audit_log FORGED_CARD
        PM->>PM: THẺ GIẢ, không gửi thêm lệnh nào
    end
```

`CardDesk` kiểm ở chỗ **mở phiên**, không phải ở từng màn hình. Màn hình viết sau không thể quên bước kiểm, và tráo thẻ
giữa chừng thì phiên mới lại bị kiểm từ đầu.

| Nhãn | Khi nào | Dùng tiếp được |
|---|---|---|
| Thẻ thật | chữ ký khớp, còn hạn | có |
| Hết hạn | chữ ký khớp, quá hạn | nạp và gia hạn được, không thanh toán được |
| THẺ GIẢ | chữ ký không khớp | không |
| Thẻ lạ | mã thẻ không có trong CSDL | không |
| Báo mất, Đã thay, Vô hiệu | theo sổ của trường hoặc theo chip | không |
| Chưa kiểm được | CSDL lỗi | không, thà dừng còn hơn cho qua |

## 5. Một lần trả tiền đi qua những đâu

```mermaid
sequenceDiagram
    participant PM as Phần mềm
    participant DB as Sổ (CSDL)
    participant The as Thẻ
    PM->>The: VERIFY_PIN
    PM->>The: GET_STATUS, GET_BALANCE, GET_HISTORY
    PM->>DB: đối soát thẻ với sổ
    PM->>DB: ghi giao dịch PENDING, chờ counter n+1, kèm hóa đơn
    PM->>The: PAY (tiền, ngày, nonce)
    Note over The: kiểm PIN, số dư, hạn mức<br/>ký biên nhận<br/>trong MỘT giao dịch: trừ tiền, ghi lịch sử, counter + 1<br/>đóng phiên PIN
    The-->>PM: số dư mới, counter mới, chữ ký
    PM->>PM: kiểm chữ ký bằng khóa công khai trong sổ
    PM->>DB: CONFIRMED, lưu chữ ký
```

Nạp tiền đi cùng đường, chỉ thêm một bước: trường ký lệnh nạp kèm counter hiện tại.
Ghi sổ **trước** khi gửi lệnh, nên hỏng ở bước nào lần sau cũng dò ra được:

| Hỏng lúc nào | Trong sổ | Lần sau |
|---|---|---|
| Thẻ từ chối (`9401`, `9403`…) | FAILED ngay | – |
| Mất kết nối trước khi lệnh tới thẻ | PENDING | lịch sử trên thẻ không có → FAILED, tính tiền lại |
| Mất kết nối sau khi thẻ đã trừ | PENDING | lịch sử trên thẻ có đúng counter, đúng số tiền → CONFIRMED, **không trừ lần hai** |
| CSDL chết sau khi thẻ đã trừ | PENDING | biên nhận nằm trong file `bien-nhan-cho.txt`, CSDL chạy lại là ghi nốt, còn nguyên chữ ký |

### Đối soát

`Ledger.reconcile` chạy sau mỗi lần nhập PIN đúng và trước mọi lệnh làm counter tăng. **Tiền thật nằm trên thẻ, sổ chép
lại.** Lệch nhau thì sửa sổ theo thẻ và để lại dòng đỏ trong nhật ký.

1. Ghi nốt biên nhận đang nằm trong file chờ.
2. Counter trên thẻ **nhỏ hơn** trong sổ: bộ nhớ thẻ bị khôi phục về bản cũ. Dừng, giữ thẻ lại.
3. Từng giao dịch PENDING: tìm trong lịch sử trên thẻ, thành CONFIRMED hoặc FAILED.
4. Thẻ có giao dịch mà sổ không biết: chép vào sổ, báo động.
5. Số dư hoặc counter vẫn lệch: báo động.
6. Lưu số dư, counter mới nhất vào `cards`.

## 6. Ai được làm gì

`Access.require` nằm trong từng dịch vụ. Giấu nút trên màn hình chỉ cho gọn, không phải là phân quyền.

| Việc | Quản trị | Thu ngân | Chủ thẻ (không đăng nhập) |
|---|---|---|---|
| Bán hàng | có | có | |
| Nạp tiền, nâng hạn mức, phát hành, sửa hồ sơ, xem PUK | có | | |
| Báo mất, vô hiệu, thực đơn, nhân viên, báo cáo | có | | |
| Xem ví, hạ hạn mức, đổi PIN, đổi SĐT | có PIN của thẻ | có PIN của thẻ | có PIN của thẻ |

Không có tài khoản mặc định. Lần mở đầu tiên phần mềm bắt tạo tài khoản quản trị.

## 7. Cơ sở dữ liệu

```mermaid
erDiagram
    students ||--o{ cards : "có"
    cards ||--o{ transactions : "có"
    staff ||--o{ transactions : "thực hiện"
    staff ||--o{ audit_log : "gây ra"
    transactions ||--o| orders : "của hóa đơn"
    staff ||--o{ orders : "bán"
    orders ||--|{ order_items : "gồm"
    menu_items ||--o{ order_items : "là món"
    students {
        varchar student_id PK
        varchar full_name
        date dob
        varchar class_code
        varchar faculty
        varchar phone
        varchar type "STUDENT, STAFF"
    }
    cards {
        bigint card_id PK
        varchar student_id FK
        varchar status "PENDING, ACTIVE, LOST, REPLACED, TERMINATED"
        varbinary public_key UK
        varbinary puk_enc "AES-GCM"
        datetime issued_at
        date expires_at
        int last_counter
        int last_balance "nghìn đồng"
    }
    transactions {
        bigint id PK
        bigint card_id FK
        varchar type "TOPUP, PAY, TRANSFER"
        int amount "nghìn đồng"
        varchar status "PENDING, CONFIRMED, FAILED"
        int expected_counter
        int card_counter "duy nhất trong một thẻ"
        int balance_after
        date tx_day
        varbinary nonce
        varbinary signature "chữ ký của thẻ"
        int staff_id FK
        datetime created_at
    }
    orders {
        bigint id PK
        bigint transaction_id FK
        int cashier_id FK
        int total
        datetime created_at
    }
    order_items {
        bigint order_id PK
        int item_id PK
        int qty
        int unit_price "giá lúc bán"
    }
    menu_items {
        int id PK
        varchar name UK
        int price
        varchar category
        boolean available
    }
    staff {
        int id PK
        varchar username UK
        char password_hash "BCrypt"
        varchar role "ADMIN, CASHIER"
    }
    audit_log {
        bigint id PK
        int staff_id FK
        varchar action
        bigint card_id
        varchar detail
        datetime created_at
    }
```

## 8. Lựa chọn thiết kế nên biết lý do

- **Không có cột `daily_limit` trong CSDL.** Hạn mức nằm trên thẻ và thẻ là bên kiểm; chép thêm một bản chỉ sinh ra lệch.
- **Xuất Excel không dùng Apache POI.** File `.xlsx` là zip chứa XML, `XlsxWriter` tự ghi, khỏi kéo thêm thư viện nặng.
- **Thẻ ký biên nhận trước khi ghi EEPROM.** Ký hỏng thì chưa có gì đổi; ghi xong mới trả lời.
- **Hạn mức nằm trong khối ví**, dùng chung bản mã với số dư, nên cũng được mã hóa.
- **Mỗi màn cần PIN tự hỏi PIN tại chỗ.** Phiên đang mở thì dùng lại; riêng Bán hàng lần nào cũng hỏi, vì người đứng
  trước quầy có thể đã đổi.

Chỗ khác với bản đặc tả ban đầu của nhóm nằm ở [APDU.md, mục 8](APDU.md#8-khác-với-bản-đặc-tả-ban-đầu).

## 9. Hạn chế nên tự nêu khi báo cáo

- **PIN chỉ có 1.000.000 khả năng.** Ai đọc được cả `pinSalt` lẫn `pinWrap` từ chip thì dò ra PIN trong vài giây.
  Chip chống đọc trộm mới là lớp bảo vệ chính; mã hóa là lớp thứ hai, và READ_RAW cố ý không trả hai thứ đó.
- PIN đi từ máy tính xuống thẻ dạng rõ, nên giả định máy tính và đầu đọc tin cậy được. Máy bán hàng độc hại có thể trừ số
  tiền khác số hiện trên màn hình; thẻ không có màn hình nên không chống được việc này.
- **Ngày do máy tính đưa cho thẻ**, vì thẻ không có đồng hồ. Vặn tiến đồng hồ thì hạn mức được tính lại. Vặn lùi thì không.
- Mật khẩu của `school.p12` nằm cùng thư mục với nó. Ai chép được cả thư mục là ký thay trường được, tức là nạp được tiền.
  Làm thật thì khóa này phải nằm trong thiết bị chuyên dụng (HSM). Đối soát phát hiện được, nhưng chỉ sau khi đã xảy ra.
- Thẻ mất đúng lúc đang có giao dịch treo thì không ai biết thẻ đã trừ chưa. Khi cấp lại, phần mềm chuyển số dư trong sổ và
  để lại dòng đỏ để phòng quản lý kiểm lại.
- RSA-1024 và SHA-1 là giới hạn của Java Card 2.2.2, chỉ dùng cho đồ án.
- READ_RAW chỉ để demo, nạp thẻ thật thì tắt bằng hằng `DEMO` trong applet.
- jCardSim không hoàn tác giao dịch khi rút thẻ. Kịch bản "mất điện đúng lúc đang ghi" phải thử trên JCIDE hoặc thẻ thật.
