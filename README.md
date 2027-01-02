# Thẻ căn tin trường

Đồ án môn Smart Card. Một chiếc thẻ vừa là thẻ tên của sinh viên, vừa là ví tiền để ăn ở căn tin: phòng quản lý phát hành
thẻ và nạp tiền, thu ngân bán hàng, chủ thẻ tự xem ví. Tiền nằm trên thẻ, được mã hóa, và mỗi lần trả tiền thẻ ký một biên nhận.

![Màn hình bán hàng](docs/ban-hang.png)

## Chạy thử trong vài phút

Cần Windows và **JDK 21** (17 cũng được, từ 25 trở lên thì chưa). Không cần thẻ thật, đầu đọc, JCIDE hay MySQL.
Lần đầu cần mạng để tải Gradle và JavaFX.

1. Tải mã nguồn về đường dẫn không dấu, không khoảng trắng, ví dụ `C:\code\smartcard`.
2. Bấm đúp **`chay-demo.bat`**: hộp thẻ ảo và phần mềm cùng mở ra.
3. Tạo tài khoản quản trị → **Cắm thẻ** → **Phát hành thẻ** → **Nạp tiền** → **Bán hàng**.

Bấm đúp **`chay-kiem-thu.bat`** để chạy 182 bài kiểm thử và mở báo cáo.

## Chức năng

| Mã | Chức năng | Điểm chính |
|---|---|---|
| F1 | Phát hành thẻ | hồ sơ, ảnh, PIN, PUK; khóa riêng RSA sinh ngay trên thẻ |
| F2 | PIN và giới hạn lần sai | sai 3 lần là khóa, rút thẻ cắm lại không được thêm lượt |
| F3 | Đổi PIN | dữ liệu không phải mã hóa lại |
| F4 | Mở khóa bằng PUK | sai PUK 5 lần là vô hiệu |
| F5 | Mã hóa dữ liệu trên thẻ | AES-128, khóa dữ liệu bọc bằng khóa sinh từ PIN |
| F6 | Xem, cập nhật thông tin | lớp, khoa, hạn thẻ phải có chữ ký của trường |
| F7 | Nhận ra thẻ giả | hỏi - đáp RSA mỗi lần cắm thẻ |
| F8 | Nạp tiền | phải có PIN **và** chữ ký của trường; lệnh cũ gửi lại bị từ chối |
| F9 | Thanh toán | thẻ tự kiểm số dư, hạn mức rồi ký biên nhận |
| F10 | Số dư, lịch sử | 10 giao dịch trên thẻ, lịch sử đầy đủ trong CSDL |
| F11 | Hạn mức mỗi ngày | hạ chỉ cần PIN, nâng phải có chữ ký của trường |
| F12 | Thực đơn, giỏ hàng, hóa đơn | hóa đơn giữ giá lúc bán |
| F13 | Báo mất, cấp lại, vô hiệu | tiền tự chuyển sang thẻ mới |
| F14 | Đối soát, báo cáo | so thẻ với sổ mỗi lần nhập PIN, xuất Excel |
| F15 | Đăng nhập, phân quyền | quản trị và thu ngân |

## Tài liệu

| File | Đọc khi |
|---|---|
| [docs/HUONG-DAN.md](docs/HUONG-DAN.md) | cài đặt, dùng từng màn, MySQL, JCIDE, lỗi hay gặp |
| [docs/KIEN-TRUC.md](docs/KIEN-TRUC.md) | muốn hiểu sản phẩm hoạt động thế nào, chuẩn bị bảo vệ |
| [docs/KIEM-THU.md](docs/KIEM-THU.md) | kiểm thử từng chức năng bằng tay, bảng test case |
| [docs/APDU.md](docs/APDU.md) | **hợp đồng** giữa applet và phần mềm, đọc trước khi viết code |

## Mã nguồn

| Thư mục | Nội dung | Chạy ở đâu |
|---|---|---|
| `card-applet/` | `CanteenApplet.java`, applet Java Card 2.2.2 | trong chip thẻ |
| `card-api/` | bảng APDU viết bằng code, mã lỗi, đổi dữ liệu sang byte | máy tính |
| `card-link/` | kết nối thẻ, phát hành, PIN, hồ sơ, ví, kiểm thẻ thật giả; bảng điều khiển dòng lệnh | máy tính |
| `card-host/` | tiến trình giữ nhiều thẻ ảo (jCardSim) | máy tính |
| `canteen-desktop/` | phần mềm JavaFX: `data/` là CSDL và kho khóa, `service/` là nghiệp vụ, `ui/` là màn hình | máy tính |
| `libs/` | thư viện đi kèm (thẻ ảo, H2, trình nối MySQL, BCrypt), không cần tải | |

## Khi viết tiếp

- **Tiền luôn tính bằng nghìn đồng** trong code, CSDL và trên thẻ; chỉ `Money` đổi sang chữ. Giao dịch mới phải đi qua
  `MoneyService` để được đối soát và ghi PENDING trước.
- **Thêm màn hình:** một file `.fxml` và một controller nhận `AppModel`. Mọi việc chạm tới thẻ đi qua `model.onCard(...)`:
  chạy trên luồng nền và chỉ chạy khi thẻ đã được kiểm là thẻ thật. Màn cần PIN thì dùng `PinGate.guard(...)`.
- **CSDL:** mọi câu SQL nằm trong `data/`, dùng tham số `?`. Thêm bảng thì thêm vào `schema.sql`; sửa bảng đã có thì phải
  thêm lệnh `ALTER TABLE` trong `Database`.
- **Đổi bảng APDU** phải báo cả nhóm và tăng số phiên bản. Đổi applet là phải phát hành lại thẻ.
- **jCardSim gốc sinh khóa RSA giống nhau cho mọi thẻ**; bản trong `libs/` đã vá, xem [libs/README.md](libs/README.md).
- **Không đưa thư mục dữ liệu `the-can-tin` lên GitHub**: trong đó có khóa của trường.
- Mỗi người tách nhánh riêng từ `main`, mở pull request, một người khác xem và chạy kiểm thử trước khi gộp.

**Chưa thử** trên Windows, JCIDE và thẻ JCOP thật. Những gì đã kiểm nằm ở [docs/KIEM-THU.md, mục 3](docs/KIEM-THU.md#3-đã-kiểm-những-gì-ở-đâu).

## Tham khảo

Phần applet học từ dự án [MarketCard](https://github.com/tmcoi1604/marketcard); danh sách từng chỗ giống và khác ở
[docs/APDU.md, mục 10](docs/APDU.md#10-phần-học-từ-dự-án-marketcard).
