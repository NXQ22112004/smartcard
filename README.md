# Thẻ căn tin trường (Smart Card)

Đồ án môn Smart Card: thẻ căn tin vừa định danh sinh viên, vừa là ví điện tử.
Hiện có **phần nền**: khung applet và vòng đời thẻ (mảng 1), tầng giao tiếp với thẻ (mảng 6).

| Thư mục | Nội dung | Chạy ở đâu |
|---|---|---|
| `card-applet/` | `CanteenApplet.java`, applet Java Card 2.2.2 | trong chip thẻ |
| `card-api/` | bảng APDU viết bằng code, mã lỗi, đổi dữ liệu sang byte | máy tính |
| `card-link/` | kết nối thẻ thật, JCIDE hoặc thẻ ảo; nhật ký APDU; phát hành thẻ; bảng điều khiển thử | máy tính |
| `card-host/` | tiến trình giữ nhiều thẻ ảo (jCardSim) | máy tính |
| `docs/APDU.md` | **hợp đồng** giữa applet và phần mềm, đọc trước khi viết code | |
| `libs/` | thư viện đi kèm, không cần tải từ Maven | |

## Chạy thử, không cần JCIDE

Cần JDK 17 trở lên. Lần đầu `gradlew` tự tải Gradle nên cần mạng.

```powershell
.\gradlew.bat test                  # chạy toàn bộ kiểm thử
```

Mở hai cửa sổ dòng lệnh (gõ `chcp 65001` trước để hiện đúng tiếng Việt):

```powershell
.\gradlew.bat -q --console=plain :card-host:run     # cửa sổ 1: giữ thẻ ảo, để nguyên
.\gradlew.bat -q --console=plain :card-link:run     # cửa sổ 2: bảng điều khiển
```

Trong cửa sổ 2:

```
cam the-A
trangthai
phathanh 1001 123456
trangthai
phathanh 1002 123456      (thẻ từ chối: đã phát hành)
vohieu
```

Mỗi lệnh đều in APDU gửi đi và nhận về; PIN và PUK hiện thành `**`.

## Chạy với JCIDE

1. JCIDE: **File → New → Project**; package `canteen`, Package AID `F043414E5445454E`;
   applet `CanteenApplet`, Applet AID `F043414E5445454E01`.
2. Thay nội dung file applet bằng `card-applet/src/main/java/canteen/CanteenApplet.java`.
3. Bật **Enable PCSC Interface** trong phần cấu hình của JCIDE, rồi **Build** và **Run**.
4. `.\gradlew.bat -q --console=plain :card-link:run --args="pcsc"`, sau đó gõ `ketnoi`, `trangthai`, `phathanh 1001 123456`.

Đầu đọc ảo của JCIDE có thể báo "không có thẻ" dù vẫn kết nối được, vì vậy hãy bấm kết nối trực tiếp,
đừng chờ `CardWatcher` báo có thẻ.

## Đã kiểm chứng

- `gradlew test`: 44 kiểm thử, gồm chạy applet trên jCardSim, qua `javax.smartcardio`, và qua TCP với 8 đầu đọc cùng lúc.
- Bộ chuyển đổi và kiểm tra CAP của Java Card Kit 2.2.2: 0 lỗi, 0 cảnh báo.
- Thẻ tham chiếu `cref` 2.2.2 của Oracle: 28 bước phát hành và vô hiệu, có tắt nguồn hai lần. `cref` không có RSA-1024
  nên lần thử này dùng bản RSA-512.
- **Chưa thử** trên JCIDE và thẻ JCOP thật.

## Điều cần biết khi viết tiếp

- **Thêm lệnh cho mảng 2–5:** thêm `case` trong `process()`; lệnh phía máy tính đã có sẵn trong `Commands.java`.
- **Mảng 3** ghi hồ sơ lúc phát hành: thêm bước `0x04` vào `STEPS_REQUIRED` để thẻ không thể hoạt động khi chưa có hồ sơ.
- **jCardSim không hoàn tác giao dịch** (`abortTransaction` không trả dữ liệu cũ). Kịch bản "rút thẻ lúc đang trừ tiền"
  phải thử trên JCIDE.
- **jCardSim gốc sinh khóa RSA giống nhau cho mọi thẻ**; bản trong `libs/` đã vá. Nên đặt `UNIQUE` cho cột `public_key`
  để phát hiện nếu môi trường khác cũng bị.
- Tắt `card-host` là mất các thẻ ảo; tắt phần mềm thì không.
- `RSA-1024` và `SHA-1` do giới hạn của Java Card 2.2.2, chỉ dùng cho đồ án.

## Làm việc nhóm

Mỗi người làm trên nhánh riêng, mở pull request vào `main`, một người khác xem và chạy `gradlew test` trước khi gộp.
