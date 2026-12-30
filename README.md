# Thẻ căn tin trường (Smart Card)

Đồ án môn Smart Card: thẻ căn tin vừa định danh sinh viên, vừa là ví điện tử.

| Đợt | Nội dung | Tình trạng |
|---|---|---|
| Nền | bảng APDU, vòng đời thẻ, tầng giao tiếp với thẻ | xong |
| **1** | **PIN, PUK, lưu hồ sơ và ảnh lên thẻ, giao diện JavaFX** | **xong**, xem [docs/DOT-1.md](docs/DOT-1.md) |
| 2 | mã hóa AES, xác thực thẻ bằng RSA, CSDL | chưa làm |
| 3 | ví tiền, bán hàng, báo cáo | mới có màn dựng tĩnh |

| Thư mục | Nội dung | Chạy ở đâu |
|---|---|---|
| `card-applet/` | `CanteenApplet.java`, applet Java Card 2.2.2 | trong chip thẻ |
| `card-api/` | bảng APDU viết bằng code, mã lỗi, đổi dữ liệu sang byte | máy tính |
| `card-link/` | kết nối thẻ, nhật ký APDU, phát hành, PIN, hồ sơ; bảng điều khiển dòng lệnh | máy tính |
| `card-host/` | tiến trình giữ nhiều thẻ ảo (jCardSim) | máy tính |
| `canteen-desktop/` | phần mềm JavaFX: `service/` là nghiệp vụ, `ui/` là màn hình, file `.fxml` mở được bằng Scene Builder | máy tính |
| `docs/APDU.md` | **hợp đồng** giữa applet và phần mềm, đọc trước khi viết code | |
| `libs/` | thư viện của phần thẻ, không cần tải | |

## Chạy trên Windows, không cần JCIDE

Cần **JDK 21** (17 cũng được; từ 25 trở lên thì Gradle 8.14 báo `Unsupported class file major version`).
Lần đầu cần mạng để tải Gradle và JavaFX. Đặt dự án ở đường dẫn không dấu, không khoảng trắng.

**Cách nhanh:** bấm đúp `chay-demo.bat`. Nó build rồi mở hai cửa sổ: hộp thẻ ảo và phần mềm.

**Từng bước** trong PowerShell:

```powershell
.\gradlew.bat test                 # 86 bài kiểm thử
.\gradlew.bat installDist          # đóng gói, làm lại mỗi khi sửa code

.\card-host\build\install\card-host\bin\card-host.bat                       # cửa sổ 1, để nguyên
.\canteen-desktop\build\install\canteen-desktop\bin\canteen-desktop.bat     # cửa sổ 2
```

Trên phần mềm: chọn `the-A` → **Cắm thẻ** → **Điền dữ liệu mẫu** → đi hết 4 bước phát hành.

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

- 86 bài kiểm thử, có bài bấm nút trên giao diện thật đi trọn kịch bản demo đợt 1.
- Bộ chuyển đổi và kiểm tra CAP của Java Card Kit 2.2.2: 0 lỗi, 0 cảnh báo, applet khoảng 5 KB.
- Thẻ tham chiếu `cref` 2.2.2 của Oracle: 115 bước, 4 lần tắt nguồn giữa chừng. `cref` không có RSA-1024
  nên lần thử này dùng bản RSA-512.
- Đầu đọc PC/SC ảo của hệ điều hành (Linux, vpcd): phát hành, PIN, đọc hồ sơ và ảnh, rút thẻ đột ngột.
- **Chưa thử** trên Windows, JCIDE và thẻ JCOP thật.

## Điều cần biết khi viết tiếp

- **Đợt 1 lưu hồ sơ dạng bản rõ** trên thẻ. Mọi độ dài đã là bội số 16 để đợt 2 gắn AES mà không sửa bố cục.
- **Thêm lệnh:** thêm `case` trong `process()`; lệnh phía máy tính đã có sẵn trong `Commands.java`.
- **Thêm màn hình:** một file `.fxml` và một controller nhận `AppModel`. Mọi việc chạm tới thẻ đi qua
  `model.onCard(...)` để chạy trên luồng nền.
- **jCardSim không hoàn tác giao dịch** (`abortTransaction` không trả dữ liệu cũ). Kịch bản "rút thẻ lúc đang trừ tiền"
  phải thử trên JCIDE.
- **jCardSim gốc sinh khóa RSA giống nhau cho mọi thẻ**; bản trong `libs/` đã vá. Nên đặt `UNIQUE` cho cột `public_key`
  để phát hiện nếu môi trường khác cũng bị.
- Tắt `card-host` là mất các thẻ ảo; tắt phần mềm thì không.
- `RSA-1024` và `SHA-1` do giới hạn của Java Card 2.2.2, chỉ dùng cho đồ án.

## Làm việc nhóm

Mỗi người tách nhánh riêng từ `main`, mở pull request, một người khác xem và chạy `gradlew test` trước khi gộp.
Muốn sửa bảng APDU phải báo cả nhóm và tăng số phiên bản.
