# Đợt 2: mã hóa AES, xác thực thẻ bằng RSA, cơ sở dữ liệu

| Yêu cầu | Phần trên thẻ | Phần trên máy tính |
|---|---|---|
| Mã hóa hồ sơ và ảnh, khóa sinh từ PIN | SHA-256, AES-128-CBC; ISSUE_INIT sinh khóa dữ liệu | màn **Thử tấn công thẻ** để chứng minh |
| Đổi PIN không mất dữ liệu | CHANGE_PIN, UNBLOCK_PIN chỉ bọc lại khóa | – |
| Nhận ra thẻ giả | INTERNAL_AUTH, khóa riêng RSA sinh trên thẻ | `CardAuthenticator`, `CardAuthService` |
| Sửa thông tin sau khi phát hành | WRITE_DATA có chữ ký trường, SET_PHONE | `HolderService`, màn **Sửa hồ sơ**, **Hồ sơ trên thẻ** |
| Khóa của trường | giữ khóa công khai | `SchoolKeys`, file `school.p12` tạo bằng keytool |
| Cơ sở dữ liệu | – | `data/`: students, cards, staff, audit_log; H2 hoặc MySQL 8 |

**Để đợt 3:** ví tiền, bán hàng, báo cáo, đăng nhập nhân viên (bảng `staff` đã có, màn hình thì chưa).

## Khóa nào mở được cái gì

```mermaid
flowchart LR
    PIN[PIN + pinSalt] -->|SHA-256| K1[KEK_PIN]
    PUK[PUK + pukSalt] -->|SHA-256| K2[KEK_PUK]
    K1 -->|mở pinWrap| DEK[DEK, chỉ ở RAM]
    K2 -->|mở pukWrap| DEK
    DEK -->|AES-CBC| HS[hồ sơ]
    DEK -->|AES-CBC| ANH[ảnh]
```

- **DEK** (khóa dữ liệu) là số ngẫu nhiên sinh trên thẻ, dùng để mã hóa hồ sơ và ảnh. EEPROM không bao giờ chứa DEK bản rõ.
- **KEK** (khóa bọc khóa) tính lại từ PIN mỗi lần nhập, dùng xong xóa ngay.
- Đổi PIN: mở DEK bằng PIN cũ, bọc lại bằng PIN mới. Dữ liệu không phải mã hóa lại.
- PIN mới, salt mới, bản bọc mới ghi trong **một giao dịch**: rút thẻ đúng lúc đó cũng không lệch nhau.

## Kiểm thẻ mỗi lần cắm vào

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

`CardDesk` kiểm ở chỗ **mở phiên**, không phải ở từng màn hình. Màn hình viết sau này không thể quên bước kiểm,
và tráo thẻ giữa chừng thì phiên mới lại bị kiểm từ đầu.

| Kết quả | Khi nào | Dùng tiếp được |
|---|---|---|
| Thẻ thật | chữ ký khớp, còn hạn | có |
| Hết hạn | chữ ký khớp, quá hạn | có, để phòng quản lý gia hạn; đợt 3 sẽ chặn thanh toán |
| THẺ GIẢ | chữ ký không khớp | không |
| Thẻ lạ | mã thẻ không có trong CSDL | không |
| Báo mất, Đã thay, Vô hiệu | theo sổ của trường hoặc theo chip | không |
| Chưa kiểm được | CSDL lỗi | không, thà dừng còn hơn cho qua |

## Phát hành: thứ tự ghi để không mất dữ liệu

1. CSDL: thêm sinh viên, thêm dòng thẻ `PENDING` kèm PUK đã mã hóa.
2. Thẻ: ISSUE_INIT, SET_SCHOOL_KEY, GET_PUBLIC_KEY, WRITE_DATA.
3. CSDL: lưu khóa công khai của thẻ.
4. Thẻ: ISSUE_FINISH.
5. CSDL: chuyển `ACTIVE`; thẻ cũ của người đó thành `REPLACED`.

Tắt máy trước bước 4: thẻ còn trắng, phát hành lại được. Tắt máy sau bước 4: lần cắm sau phần mềm thấy thẻ thật mà
sổ còn `PENDING` thì tự hoàn tất bước 5.

## Bảng dữ liệu

```mermaid
erDiagram
    students ||--o{ cards : "có"
    staff ||--o{ audit_log : "gây ra"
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
        varchar status "PENDING, ACTIVE, LOST, REPLACED"
        varbinary public_key UK
        varbinary puk_enc "AES-GCM"
        datetime issued_at
        date expires_at
        int last_counter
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

## Thư mục dữ liệu

Lần chạy đầu, phần mềm tạo thư mục `the-can-tin` trong thư mục người dùng (`C:\Users\<tên>\the-can-tin`).
Đổi chỗ bằng tham số `--data=<đường dẫn>`.

| File | Nội dung |
|---|---|
| `can-tin.properties` | cấu hình CSDL, mật khẩu kho khóa (sinh ngẫu nhiên) |
| `school.p12` | khóa RSA của trường, khóa AES cất PUK. **Mất file này là không sửa, không vô hiệu được thẻ đã phát hành** |
| `can-tin.mv.db` | CSDL H2, chỉ có khi không dùng MySQL |

Muốn làm lại từ đầu: đóng phần mềm, xóa cả thư mục.

**Dùng MySQL 8:** sửa `can-tin.properties` rồi mở lại phần mềm. Bảng tự tạo.

```properties
db.url=jdbc:mysql://localhost:3306/can_tin?createDatabaseIfNotExist=true&allowPublicKeyRetrieval=true
db.user=root
db.password=mật khẩu của bạn
```

## Kịch bản demo

Chuẩn bị: chạy `chay-demo.bat`.

1. Cắm `the-A`, chọn **CT070244 · Nguyễn Văn An**, phát hành với PIN `123456`. Nhãn **Thẻ thật** hiện lên.
2. **Thử tấn công thẻ → Đọc trộm, không cần PIN:** chỉ thấy byte lộn xộn. Bấm **Đọc bình thường**: thẻ từ chối `6982`.
3. **Nhập PIN**, quay lại bấm **Đọc bình thường**: thấy `CT070244`, `CT7B`, số điện thoại ở cột bên phải.
4. **Đổi PIN**, đọc trộm lại: bản mã y như cũ. Nhập PIN mới, mở hồ sơ: vẫn đọc được. Khóa dữ liệu không đổi, chỉ bọc lại.
5. **Hồ sơ trên thẻ → Đổi SĐT:** chủ thẻ tự sửa, chỉ cần PIN. Đọc trộm lại: cả bản mã đổi vì dùng IV mới.
6. **Sửa hồ sơ:** đổi lớp, gia hạn. Nhật ký APDU có WRITE_DATA 240 byte = hồ sơ 112 + chữ ký trường 128.
7. **Thử tấn công thẻ → Làm và cắm thẻ giả:** cùng mã thẻ, nhãn đỏ **THẺ GIẢ**, nhập đúng PIN của nó cũng bị chặn.
8. Cắm lại `the-A`: vẫn là thẻ thật. **Quản lý thẻ → Báo mất:** thẻ bị chặn ngay.

## Bảng test case

| Mã | Bước | Kết quả mong đợi | Bài kiểm thử tự động |
|---|---|---|---|
| TC16 | Đọc thô EEPROM | không có khối nào trùng bản rõ | `EncryptionTest.eepromKhongConChuNaoDocDuoc` |
| TC17 | Tính lại bằng thư viện của Java từ PIN và từ PUK | ra đúng hồ sơ và ảnh | `EncryptionTest.mayTinhTinhLaiRaDungHoSo` |
| TC18 | Hai thẻ cùng hồ sơ, hai khối ảnh cùng nội dung | bản mã khác nhau | `EncryptionTest.cungNoiDungMaHoaRaKhacNhau` |
| TC19 | Đổi PIN, mở khóa bằng PUK | dữ liệu đọc được, bản mã không đổi | `EncryptionTest.doiPinChiBocLaiKhoa`, `moKhoaBangPukVanDocDuocDuLieu` |
| TC20 | Đăng xuất, sai PIN, rút thẻ | khóa trong RAM mất | `EncryptionTest.dongPhienLaMatKhoaTrongRam` |
| TC21 | Thẻ thật trả lời số ngẫu nhiên | chữ ký khớp; câu trả lời cũ không dùng lại được | `CardAuthTest.theThatTraLoiDung` |
| TC22 | Thẻ giả chép mã thẻ | báo thẻ giả, chặn mọi thao tác, ghi nhật ký | `BackendTest.theGiaChepMaThe` |
| TC23 | Kiểm thẻ thật xong tráo thẻ giả vào | phiên mới bị kiểm lại, chặn | `BackendTest.traoTheGiuaChung` |
| TC24 | Sửa hồ sơ thiếu PIN, thiếu chữ ký, chữ ký cho thẻ khác | `6982`, `6700`, `9404`; hồ sơ giữ nguyên | `CardAuthTest.truongSuaHoSo`, `chuKyKhongKhopThiGiuNguyenHoSo` |
| TC25 | Gửi lại lệnh sửa cũ | `9404` vì counter đã tăng | `CardAuthTest.khongGuiLaiDuocLenhSuaCu` |
| TC26 | Rút thẻ lúc đang phát hành | thẻ còn trắng, làm lại từ ISSUE_INIT | `ProfileTest.rutTheGiuaLucGhiAnh` |
| TC27 | Tắt phần mềm ngay sau khi thẻ ghi xong | lần cắm sau sổ tự hoàn tất | `BackendTest.tatMayNgaySauKhiThePhatHanh` |
| TC28 | Chép PUK đã mã hóa sang dòng của thẻ khác | không mở được | `BackendTest.pukCatKinVaGanVoiMaThe` |
| TC29 | CSDL không kết nối được | báo lỗi rõ, không thao tác với thẻ | `DesktopFlowTest.csdlLoiThiBaoRoVaChanThaoTac` |
| TC30 | Trọn kịch bản demo ở trên | mọi bước đúng | `DesktopFlowTest.kichBanDemoDot2` |

## Hạn chế nên tự nêu khi báo cáo

- **PIN chỉ có 1.000.000 khả năng.** Ai đọc được cả `pinSalt` lẫn `pinWrap` từ chip thì dò ra PIN trong vài giây.
  Chip chống đọc trộm mới là lớp bảo vệ chính; mã hóa là lớp thứ hai, và READ_RAW cố ý không trả hai thứ đó.
- PIN đi từ máy tính xuống thẻ dạng rõ, nên giả định máy tính và đầu đọc tin cậy được.
- Mật khẩu của `school.p12` nằm cùng thư mục với nó. Ai chép được cả thư mục là ký thay trường được. Làm thật thì khóa
  này phải nằm trong thiết bị chuyên dụng (HSM) hoặc thẻ thông minh của quản trị viên.
- RSA-1024 và SHA-1 là giới hạn của Java Card 2.2.2, chỉ dùng cho đồ án.
- READ_RAW chỉ để demo, nạp thẻ thật thì tắt bằng hằng `DEMO` trong applet.
- jCardSim không mô phỏng việc hoàn tác giao dịch khi rút thẻ, nên kịch bản "rút thẻ đúng lúc đổi PIN" phải thử trên JCIDE.
