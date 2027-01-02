# Cài đặt và sử dụng

## 1. Cần có gì

| Cần có | Bản nên dùng | Ghi chú |
|---|---|---|
| Windows | 10 hoặc 11, 64 bit | JCIDE chỉ chạy trên Windows; phần còn lại chạy được cả trên Linux |
| JDK | 21 | 17 cũng được. Từ 25 trở lên Gradle 8.14 báo `Unsupported class file major version` |
| Git | bản mới nhất | |
| Mạng | chỉ cần ở lần đầu | tải Gradle và JavaFX |
| JCIDE, MySQL 8 | không bắt buộc | xem mục 5 và 6 |

Mở PowerShell, chạy từng dòng rồi đóng và mở lại PowerShell:

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
winget install Git.Git
```

Kiểm tra: `java -version` phải hiện 21, biến `JAVA_HOME` phải trống hoặc trỏ tới JDK 21.

## 2. Tải và chạy

```powershell
mkdir C:\code
cd C:\code
git clone https://github.com/NXQ22112004/smartcard.git
cd smartcard
```

Đặt dự án ở đường dẫn không dấu, không khoảng trắng, không nằm trong OneDrive.

**Chạy phần mềm:** bấm đúp `chay-demo.bat`. Nó build rồi mở hai cửa sổ: hộp thẻ ảo (để yên) và phần mềm.
**Chạy kiểm thử:** bấm đúp `chay-kiem-thu.bat`, xem [KIEM-THU.md](KIEM-THU.md).

Muốn chạy từng bước trong PowerShell:

```powershell
.\gradlew.bat installDist          # đóng gói, làm lại mỗi khi sửa code
.\card-host\build\install\card-host\bin\card-host.bat                       # cửa sổ 1, để nguyên
.\canteen-desktop\build\install\canteen-desktop\bin\canteen-desktop.bat     # cửa sổ 2
```

Mạng chặn Maven Central thì tải JavaFX SDK về, giải nén rồi thêm `-PjavafxLib=C:\javafx-sdk\lib` vào lệnh `gradlew`.

## 3. Dùng lần đầu

1. Tạo tài khoản quản trị, mật khẩu ít nhất 8 ký tự. Không có mật khẩu mặc định.
2. **Nhân viên:** thêm một tài khoản quyền Thu ngân.
3. Chọn `the-A`, bấm **Cắm thẻ**. Nhãn hiện *Chưa phát hành*.
4. **Phát hành thẻ:** chọn một người ở ô **Có trong CSDL**, chọn ảnh, chủ thẻ đặt PIN. Ghi lại PUK.
5. **Nạp tiền, hạn mức:** chủ thẻ nhập PIN, nhập số tiền, **Ký và nạp tiền**.
6. **Bán hàng:** chọn món, **Thanh toán bằng thẻ**, chủ thẻ nhập PIN, thu ngân nhìn ảnh rồi bấm **Trừ …**.

| Màn hình | Ai dùng | Có hỏi PIN | Làm gì |
|---|---|---|---|
| Phát hành thẻ | quản trị | đặt PIN mới | 4 bước: thông tin, ảnh, PIN, kết quả |
| Nạp tiền, hạn mức | quản trị | có | cộng tiền, đổi hạn mức mỗi ngày |
| Sửa hồ sơ | quản trị | có | đổi lớp, khoa, gia hạn thẻ |
| Mở khóa bằng PUK | quản trị | không | đặt PIN mới khi thẻ bị khóa hoặc quên PIN |
| Quản lý thẻ | quản trị | không | tìm thẻ, báo mất, bỏ báo mất, vô hiệu |
| Thực đơn | quản trị | không | thêm món, đổi giá, tạm hết |
| Báo cáo | quản trị | không | doanh thu, món bán chạy, ca thu ngân, nhật ký, xuất Excel |
| Nhân viên | quản trị | không | thêm tài khoản, đặt lại mật khẩu |
| Bán hàng | thu ngân, quản trị | lần nào cũng hỏi | giỏ hàng, thanh toán, hóa đơn |
| Nhập PIN | chủ thẻ | có | mở, đóng phiên PIN |
| Ví của tôi | chủ thẻ | có | số dư, lịch sử, biểu đồ tuần, tự hạ hạn mức |
| Hồ sơ trên thẻ | chủ thẻ | có | xem thông tin và ảnh, tự đổi SĐT |
| Đổi PIN | chủ thẻ | PIN cũ | đổi PIN |
| Thử tấn công thẻ | ai cũng mở được | tùy phần | đọc trộm, thẻ giả, tự nạp tiền, gửi lại lệnh cũ |

Phiên PIN mở ở màn nào thì dùng được ở mọi màn của chủ thẻ, cho đến khi rút thẻ, đóng phiên, hoặc nạp và trả tiền xong.

## 4. Thư mục dữ liệu

Lần chạy đầu, phần mềm tạo thư mục `the-can-tin` trong thư mục người dùng (`C:\Users\<tên>\the-can-tin`).
Đổi chỗ bằng tham số `--data=<đường dẫn>`.

| File | Nội dung |
|---|---|
| `can-tin.properties` | cấu hình CSDL, mật khẩu kho khóa (sinh ngẫu nhiên) |
| `school.p12` | khóa RSA của trường, khóa AES cất PUK. **Mất file này là không sửa, không vô hiệu được thẻ đã phát hành** |
| `can-tin.mv.db` | CSDL H2, chỉ có khi không dùng MySQL |
| `bien-nhan-cho.txt` | chỉ có khi CSDL lỗi đúng lúc thẻ vừa trừ tiền; phần mềm tự ghi nốt rồi xóa |

**Không đưa thư mục này lên GitHub.** Muốn làm lại từ đầu, hoặc quên mật khẩu quản trị duy nhất: đóng phần mềm, xóa cả
thư mục. Khi đó thẻ đã phát hành thành *Thẻ lạ*.

## 5. Dùng MySQL 8

Sửa `can-tin.properties` rồi mở lại phần mềm. Bảng tự tạo, kèm năm người mẫu. Dữ liệu trong H2 không tự chuyển sang.

```properties
db.url=jdbc:mysql://localhost:3306/can_tin?createDatabaseIfNotExist=true&allowPublicKeyRetrieval=true
db.user=root
db.password=mật khẩu của bạn
```

Góc phải phần mềm ghi `CSDL: MySQL` là đã dùng được.

## 6. Chạy với JCIDE

> Dự án chưa được chạy thử trên JCIDE. Các bước dưới đây tổng hợp từ tài liệu của JavaCardOS; tên menu có thể khác theo phiên bản.

1. **File → New → Project**, Java Card 2.2.2; package `canteen`, Package AID `F043414E5445454E`;
   applet `CanteenApplet`, Applet AID `F043414E5445454E01`.
2. Thay nội dung file applet bằng `card-applet/src/main/java/canteen/CanteenApplet.java`.
3. **Tool → IDE Options → Run/Debug → Configuration**, đánh dấu **Enable PCSC Interface**.
4. **Build**, rồi **Run**. Chờ dòng `You can send apdu with PC/SC interface now` trong Debug Shell.
5. Trên phần mềm, mở ô **Đầu đọc**, chọn `JAVACOS Virtual Contact Reader 0`, bấm **Kết nối**. Không cần `card-host`.

Mỗi lần bấm **Run** là một thẻ trắng mới. Tắt pyApduTool trước, vì nó giữ đầu đọc.

## 7. Bảng điều khiển dòng lệnh

Dùng khi muốn gửi APDU bằng tay. Cần `card-host` đang chạy; với JCIDE thì thêm `pcsc` vào cuối lệnh.

```powershell
chcp 65001
.\card-link\build\install\card-link\bin\card-link.bat
```

```
cam the-B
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

Bảng điều khiển dùng khóa trường riêng để thử, nên thẻ phát hành ở đây sẽ là *Thẻ lạ* trong phần mềm.

## 8. Sửa code xong thì chạy lại thế nào

Đóng phần mềm và hộp thẻ ảo trước, vì Windows khóa file đang chạy.

| Vừa sửa | Làm lại |
|---|---|
| Phần mềm | `chay-kiem-thu.bat`, rồi `chay-demo.bat` |
| Applet | như trên. Thẻ ảo cũ mất, phải phát hành lại; dòng cũ trong CSDL tự thành Đã thay |
| Applet, đang dùng JCIDE | sửa file trong repo trước, chép sang JCIDE, **Stop** → **Build** → **Run** |
| `schema.sql` | thêm bảng thì tự có; sửa bảng cũ thì thêm `ALTER TABLE` trong `Database`, hoặc xóa thư mục dữ liệu |
| `docs/APDU.md` | chạy kiểm thử, có bài so bảng này với code |

## 9. Lỗi hay gặp

| Thấy gì | Vì sao | Cách sửa |
|---|---|---|
| `Unsupported class file major version 69` | đang dùng JDK 25 | cài JDK 21, đổi `JAVA_HOME` |
| `release version 17 not supported`, `invalid flag: --release` | JDK quá cũ (8 hoặc 11) | như trên |
| `JAVA_HOME is not set and no 'java' command…` | chưa cài JDK hoặc chưa mở lại cửa sổ | cài JDK 21, mở PowerShell mới |
| `Could not resolve org.openjfx…` | mạng chặn Maven Central | đổi mạng, hoặc dùng `-PjavafxLib` ở mục 2 |
| Lỗi khi tải `services.gradle.org` | mạng chặn hoặc mất mạng | đổi mạng, hoặc chép thư mục `%USERPROFILE%\.gradle\wrapper` từ máy đã chạy được |
| `installDist` báo không ghi đè được file | phần mềm hoặc hộp thẻ ảo đang mở | tắt hết rồi chạy lại |
| `Address already in use` | hộp thẻ ảo đang chạy ở cửa sổ khác | dùng cửa sổ đó, hoặc đổi cổng: `card-host.bat 9027` và `canteen-desktop.bat --port=9027` |
| *Không nối được card-host ở cổng 9026* | chưa bật hộp thẻ ảo | bật `card-host`, bấm **Kết nối** |
| *Thẻ dùng bảng lệnh 12, phần mềm dùng 13* | applet trên thẻ là bản cũ | nạp lại `CanteenApplet.java`, phát hành lại |
| *Thẻ đang cắm đã phát hành* | mỗi thẻ chỉ phát hành một lần | **Thêm thẻ trắng**, chọn thẻ mới, **Cắm thẻ** |
| Nhãn *Thẻ lạ* | thẻ phát hành bằng bảng điều khiển, trên máy khác, hoặc trước khi xóa thư mục dữ liệu | phát hành thẻ trắng mới từ phần mềm |
| *Vượt hạn mức chi tiêu hôm nay* | thẻ mới chỉ cho chi 100.000 đ mỗi ngày | quản trị nâng ở **Nạp tiền, hạn mức** |
| *Phần mềm đang mở ở một cửa sổ khác* | H2 chỉ cho một cửa sổ dùng | đóng cửa sổ kia; không thấy thì tắt tiến trình Java trong Task Manager |
| *Không mở được kho khóa…* | `keystore.password` bị sửa, hoặc `school.p12` lấy từ máy khác | trả lại đúng cặp hai file |
| *Lỗi CSDL (MySQL)…* | MySQL chưa chạy, sai cổng, sai tài khoản | kiểm tra ba dòng ở mục 5, bấm **Kết nối** |
| Bảng điều khiển hiện chữ lạ | cửa sổ chưa dùng UTF-8 | gõ `chcp 65001` rồi mở lại |
| *Không thấy đầu đọc thẻ nào* | JCIDE chưa bật PC/SC hoặc thiếu driver | làm lại bước 3 ở mục 6 |
| *Thẻ này không có applet căn tin* (`6A82`) | AID trong JCIDE sai, hoặc chưa cài applet | so lại hai AID ở mục 6, Build và Run lại |
