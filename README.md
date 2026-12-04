# Thẻ căn tin trường (Smart Card)

Đồ án thẻ thông minh cho căn tin trường. Gồm 2 phần:

- **StudentCanteenCard/**: applet Java Card chạy trên thẻ, tức là trên thẻ ảo JCVM của JCIDE.
- **CanteenCardManager (1)/**: phần mềm quản lý thẻ, viết bằng Flask và pyscard, chạy trên trình duyệt tại `http://127.0.0.1:5000`.

Bản hiện tại đã có:

- **F1 Phát hành thẻ:** chủ thẻ tự đặt PIN; thẻ nhận PUK 8 số riêng.
- **F2 Xác thực PIN:** sai 3 lần thì thẻ bị khóa.
- **F3 Đổi PIN.**
- **F4 Mở khóa:** dùng PUK riêng của từng thẻ và đặt PIN mới; sai PUK 5 lần thì thẻ bị vô hiệu.
- **F5 Hồ sơ:** hồ sơ 112 byte và ảnh JPEG tối đa 8 KB lưu trên thẻ.

Lý thuyết, cơ chế và cách triển khai F4, F5 viết chi tiết trong file Word [bao-cao/The-can-tin-F4-F5-ly-thuyet-co-che-trien-khai.docx](bao-cao/The-can-tin-F4-F5-ly-thuyet-co-che-trien-khai.docx).

## Cấu trúc thư mục

```
StudentCanteenCard/                  project JCIDE
  src/StudentCanteenApplet/StudentCanteenApplet.java   applet (AID 11 22 33 44 55 00 00)
CanteenCardManager (1)/              phần mềm máy tính
  app.py                             backend Flask: 11 API, gửi lệnh APDU xuống thẻ
  templates/index.html, static/      giao diện web
  kiem_tra_dau_doc.py                kiểm tra Windows có thấy thẻ ảo không
  requirements.txt                   Flask, pyscard, Pillow
bao-cao/                             các file Word báo cáo
```

## Cài đặt và chạy (Windows)

1. **Thẻ ảo:** mở JCIDE.
   - Vào **Tool → IDE Option**, tick **Enable PCSC interface**. Bỏ bước này thì web sẽ báo "Chưa thấy thẻ trong đầu đọc".
   - Mở project `StudentCanteenCard`, bấm **Build** rồi **Debug**. Để nguyên JCIDE trong lúc dùng web.
2. **Thư viện Python** (chỉ cần làm lần đầu, hoặc khi `requirements.txt` đổi). Mở PowerShell trong thư mục `CanteenCardManager (1)` rồi chạy:
   ```bash
   py -m pip install -r requirements.txt
   ```
3. **Chạy web:**
   ```bash
   py app.py
   ```
   Mở trình duyệt tới `http://127.0.0.1:5000`.
4. **Kết nối:** chọn đầu đọc **JAVACOS Virtual Contact Reader 0**, rồi bấm **Kết nối và chọn applet**.

Nếu không kết nối được, chạy lệnh dưới đây và đọc kết quả. "CO the" kèm "SW = 90 00" nghĩa là thẻ ảo đã sẵn sàng.

```bash
py kiem_tra_dau_doc.py
```

## Demo F4 và F5 (5 bước)

1. **Phát hành.** Thẻ đang ở trạng thái *Chưa phát hành*.
   - Nhập 8 trường hồ sơ, chọn ảnh, đặt PIN `123456` (nhập 2 lần), rồi bấm **Phát hành thẻ**.
   - Khung vàng hiện **PUK 8 số**. Ghi lại PUK rồi bấm "Tôi đã ghi lại PUK".
2. **Rút thẻ rồi cắm lại:** bấm **Kết nối và chọn applet** lần nữa.
   - Bấm **Đọc hồ sơ**: thẻ từ chối vì chưa nhập PIN.
   - Nhập PIN `123456`, đọc lại: hiện đủ hồ sơ và ảnh.
3. **Khóa thẻ.** Nhập sai PIN 3 lần. Thẻ báo "còn 2", rồi "còn 1", rồi "Thẻ đã bị khóa"; trạng thái chuyển sang *Khóa PIN*.
4. **Mở khóa bằng PUK.**
   - Nhập PUK sai: thẻ báo "Sai mã, còn 4 lần thử".
   - Nhập PUK đúng cùng PIN mới `111222`: trạng thái về *Hoạt động*, lại được 3 lần nhập PIN.
5. **Kiểm tra lại.**
   - Nhập PIN mới rồi đọc hồ sơ: dữ liệu và ảnh còn nguyên.
   - Khung **Nhật ký APDU** cho thấy mọi lệnh đã gửi, trong đó PIN và PUK đều bị che thành `**`.

## Bảng lệnh APDU (CLA = 80)

| Lệnh | APDU | Dữ liệu | Kết quả |
|---|---|---|---|
| GET_STATUS | `80 10 00 00 0D` | — | mã thẻ 8 · trạng thái 1 · số lần PIN 1 · độ dài ảnh 2 · đã nhập PIN 1 |
| ISSUE_INIT | `80 11 00 00 16` | mã thẻ 8 · PIN 6 · PUK 8 | 9000 / 6700 / 6A80 / 6985 |
| ISSUE_FINISH | `80 14 00 00 00` | — | 9000; sau đó thẻ chuyển Chưa phát hành → Hoạt động |
| VERIFY_PIN | `80 20 00 00 06` | PIN 6 | 9000 / 63Cx / 6983 |
| CHANGE_PIN | `80 21 00 00 0C` | PIN cũ 6 · PIN mới 6 | 9000 / 63Cx / 6983 / 6A80 |
| UNBLOCK_PIN | `80 22 00 00 0E` | PUK 8 · PIN mới 6 | 9000 / 63Cx / 6983 (sai PUK lần 5: thẻ Vô hiệu) |
| WRITE_DATA hồ sơ | `80 30 01 00 70` | 112 byte | 9000 / 6700 / 6982 |
| WRITE_DATA ảnh | `80 30 02 <khối> <độ dài>` | ≤ 240 byte | 9000 / 6A86 (khối ≥ 35) / 6A80 (vượt 8192 byte) |
| READ_DATA hồ sơ | `80 31 01 00 70` | — | 112 byte |
| READ_DATA ảnh | `80 31 02 <khối> <độ dài>` | — | ≤ 240 byte |

**Trạng thái thẻ:** 00 Chưa phát hành, 01 Hoạt động, 02 Khóa PIN, 03 Vô hiệu.

**Ý nghĩa mã trả về:**

- 63Cx: sai mã, còn x lần thử;
- 6983: thẻ đã khóa;
- 6985: thẻ không ở trạng thái phù hợp;
- 6982: chưa nhập PIN.

## Lỗi thường gặp

| Hiện tượng | Cách xử lý |
|---|---|
| "Chưa thấy thẻ trong đầu đọc" | Bật **Enable PCSC interface** trong JCIDE, bấm Build rồi Debug, sau đó kết nối lại |
| "Không chọn được applet (Không tìm thấy applet)" | Build rồi Debug lại project trong JCIDE |
| "Đầu đọc đang bị chương trình khác giữ" | Đóng PyApduTool hoặc chương trình khác đang dùng đầu đọc |
| `ModuleNotFoundError: No module named 'PIL'` | Chạy lại `py -m pip install -r requirements.txt` |
| "Thẻ không ở trạng thái phù hợp" khi phát hành | Thẻ đã phát hành rồi. Muốn có thẻ trắng: dừng Debug rồi Debug lại trong JCIDE |
