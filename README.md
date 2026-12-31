# Thẻ căn tin trường (Smart Card)

Đồ án môn Smart Card: thẻ căn tin vừa định danh sinh viên, vừa là ví điện tử.

| Đợt | Nội dung | Tình trạng |
|---|---|---|
| Nền | bảng APDU, vòng đời thẻ, tầng giao tiếp với thẻ | xong |
| 1 | PIN, PUK, lưu hồ sơ và ảnh lên thẻ, giao diện JavaFX | xong, xem [docs/DOT-1.md](docs/DOT-1.md) |
| 2 | mã hóa AES, nhận ra thẻ giả bằng RSA, CSDL, sửa hồ sơ | xong, xem [docs/DOT-2.md](docs/DOT-2.md) |
| **3** | **ví tiền, bán hàng, đối soát, cấp lại thẻ, đăng nhập, báo cáo** | **xong**, xem [docs/DOT-3.md](docs/DOT-3.md) |

| Thư mục | Nội dung | Chạy ở đâu |
|---|---|---|
| `card-applet/` | `CanteenApplet.java`, applet Java Card 2.2.2 | trong chip thẻ |
| `card-api/` | bảng APDU viết bằng code, mã lỗi, đổi dữ liệu sang byte | máy tính |
| `card-link/` | kết nối thẻ, nhật ký APDU, phát hành, PIN, hồ sơ, ví, kiểm thẻ thật giả; bảng điều khiển dòng lệnh | máy tính |
| `card-host/` | tiến trình giữ nhiều thẻ ảo (jCardSim) | máy tính |
| `canteen-desktop/` | phần mềm JavaFX: `data/` là CSDL và kho khóa, `service/` là nghiệp vụ, `ui/` là màn hình, file `.fxml` mở được bằng Scene Builder | máy tính |
| `docs/APDU.md` | **hợp đồng** giữa applet và phần mềm, đọc trước khi viết code | |
| `libs/` | thư viện đi kèm (thẻ ảo, H2, trình nối MySQL, BCrypt), không cần tải | |

## Chạy trên Windows, không cần JCIDE

Cần **JDK 21** (17 cũng được; từ 25 trở lên thì Gradle 8.14 báo `Unsupported class file major version`).
Lần đầu cần mạng để tải Gradle và JavaFX. Đặt dự án ở đường dẫn không dấu, không khoảng trắng.

**Cách nhanh:** bấm đúp `chay-demo.bat`. Nó build rồi mở hai cửa sổ: hộp thẻ ảo và phần mềm.

**Từng bước** trong PowerShell:

```powershell
.\gradlew.bat test                 # 182 bài kiểm thử
.\gradlew.bat installDist          # đóng gói, làm lại mỗi khi sửa code

.\card-host\build\install\card-host\bin\card-host.bat                       # cửa sổ 1, để nguyên
.\canteen-desktop\build\install\canteen-desktop\bin\canteen-desktop.bat     # cửa sổ 2
```

Lần đầu mở, phần mềm bắt tạo tài khoản quản trị (mật khẩu ít nhất 8 ký tự). Sau đó: chọn `the-A` → **Cắm thẻ** →
**Phát hành thẻ**, chọn một người ở ô **Có trong CSDL**, đi hết 4 bước → **Nạp tiền** → **Bán hàng**.
Kịch bản demo đầy đủ ở [docs/DOT-3.md](docs/DOT-3.md#kịch-bản-demo).

**CSDL:** không phải cài gì. Lần đầu chạy, phần mềm tạo thư mục `the-can-tin` trong thư mục người dùng, gồm CSDL H2, khóa
của trường và file cấu hình. Muốn dùng MySQL 8 thì sửa `can-tin.properties` trong đó, xem [docs/DOT-2.md](docs/DOT-2.md).

**Bảng điều khiển dòng lệnh**, khi muốn gửi APDU bằng tay (gõ `chcp 65001` trước để hiện đúng tiếng Việt):

```powershell
.\card-link\build\install\card-link\bin\card-link.bat
```

```
cam the-A
phathanh 1001 123456
hoso                      (thẻ từ chối: chưa nhập PIN)
pin 123456
hoso
nap 200                   (200.000 đ, lệnh có chữ ký của trường)
pin 123456                (giao dịch xong là thẻ đóng phiên PIN)
tra 40
pin 123456
lichsu
tho                       (đọc thô EEPROM: chỉ thấy bản mã)
thatgia                   (hỏi - đáp RSA)
gui 80 10 00 00 00
```

Mạng chặn Maven Central thì tải JavaFX SDK về, giải nén rồi thêm `-PjavafxLib=C:\javafx-sdk\lib` vào lệnh `gradlew`.

## Chạy với JCIDE

1. **File → New → Project**, Java Card 2.2.2; package `canteen`, Package AID `F043414E5445454E`;
   applet `CanteenApplet`, Applet AID `F043414E5445454E01`.
2. Thay nội dung file applet bằng `card-applet/src/main/java/canteen/CanteenApplet.java`.
3. **Tool → IDE Options → Run/Debug → Configuration**, đánh dấu **Enable PCSC Interface**.
4. **Build**, rồi **Run**. Chờ dòng `You can send apdu with PC/SC interface now` trong Debug Shell.
5. Trên phần mềm, mở ô **Đầu đọc**, chọn `JAVACOS Virtual Contact Reader 0`, bấm **Kết nối**.
   Với bảng điều khiển thì thêm `pcsc` vào cuối lệnh.

Mỗi lần bấm **Run** là một thẻ trắng mới. Tắt pyApduTool trước, vì nó giữ đầu đọc.

## Đã kiểm chứng

- 182 bài kiểm thử, có bài bấm nút trên giao diện thật đi trọn kịch bản demo của cả ba đợt.
- Bộ chuyển đổi và kiểm tra CAP của Java Card Kit 2.2.2: 0 lỗi, 0 cảnh báo, applet khoảng 8,6 KB.
- Thẻ tham chiếu `cref` 2.2.2 của Oracle: 331 bước, 9 lần tắt nguồn giữa chừng. `cref` không có RSA-1024 và không tạo được
  RSA, AES, SHA cùng lúc, nên chạy hai bản: một bản RSA-512 + AES, một bản SHA-256 + AES.
- CSDL: chạy cùng bộ bài kiểm thử trên H2 và trên MySQL 8.0; MySQL ngắt kết nối giữa chừng thì tự nối lại.
- Đầu đọc PC/SC ảo của hệ điều hành (Linux, vpcd): phát hành, PIN, hồ sơ, nạp, trả, hỏi - đáp RSA, vô hiệu.
- **Chưa thử** trên Windows, JCIDE và thẻ JCOP thật.

## Điều cần biết khi viết tiếp

- **Đổi applet là phải phát hành lại thẻ**: thẻ chạy applet 1.2 của đợt 2 không có ví.
- **Tiền luôn tính bằng nghìn đồng** trong code, CSDL và trên thẻ; chỉ `Money` đổi sang chữ. Giao dịch mới phải đi qua
  `MoneyService` để được đối soát và ghi PENDING trước.
- **Thêm màn hình:** một file `.fxml` và một controller nhận `AppModel`. Mọi việc chạm tới thẻ đi qua
  `model.onCard(...)`: chạy trên luồng nền và chỉ chạy khi thẻ đã được kiểm là thẻ thật.
- **CSDL:** mọi câu SQL nằm trong `data/`, dùng tham số `?`. Thêm bảng thì thêm vào `schema.sql`; sửa bảng đã có thì phải
  thêm lệnh `ALTER TABLE` trong `Database`, vì máy đã chạy bản cũ sẽ không tạo lại bảng.
- **Không đưa thư mục `the-can-tin` lên GitHub**: trong đó có khóa của trường.
- **jCardSim không hoàn tác giao dịch** (`abortTransaction` không trả dữ liệu cũ). Kịch bản "rút thẻ lúc đang trừ tiền"
  phải thử trên JCIDE.
- **jCardSim gốc sinh khóa RSA giống nhau cho mọi thẻ**; bản trong `libs/` đã vá. Cột `public_key` đặt `UNIQUE`
  để phát hiện nếu môi trường khác cũng bị.
- Tắt `card-host` là mất các thẻ ảo; tắt phần mềm thì không.
- `RSA-1024` và `SHA-1` do giới hạn của Java Card 2.2.2, chỉ dùng cho đồ án.

## Tham khảo

Phần applet học từ dự án [MarketCard](https://github.com/tmcoi1604/marketcard); danh sách từng chỗ giống và khác ở
[docs/APDU.md, mục 10](docs/APDU.md#10-phần-học-từ-dự-án-marketcard).

## Làm việc nhóm

Mỗi người tách nhánh riêng từ `main`, mở pull request, một người khác xem và chạy `gradlew test` trước khi gộp.
Muốn sửa bảng APDU phải báo cả nhóm và tăng số phiên bản.
