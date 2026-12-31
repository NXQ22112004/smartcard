# Đợt 1: PIN và lưu thông tin lên thẻ

> Viết cho bản đợt 1, nhánh `dot-1`. Từ đợt 2: dữ liệu trên thẻ đã mã hóa, form phát hành chọn người từ CSDL thay cho nút
> *Điền dữ liệu mẫu*, và TC13 trả `6700` thay vì `6985`. Xem [DOT-2.md](DOT-2.md).

| Yêu cầu của đề | Phần trên thẻ | Phần trên máy tính |
|---|---|---|
| Giao diện phần mềm | – | JavaFX: 5 màn chạy thật, 5 màn dựng tĩnh, nhật ký APDU |
| Tạo, đổi, kiểm tra PIN, giới hạn số lần sai | ISSUE_INIT, VERIFY_PIN, CHANGE_PIN, UNBLOCK_PIN, LOGOUT | `PinService`, màn Nhập PIN, Đổi PIN, Mở khóa |
| Lưu thông tin lên thẻ | WRITE_DATA, READ_DATA | `IssuanceService`, `ProfileService`, `PhotoCodec`, màn Phát hành, Hồ sơ |

**Chưa làm, để đợt 2:** mã hóa AES, xác thực thẻ bằng RSA, CSDL, sửa hồ sơ sau khi phát hành.

## Trạng thái thẻ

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
    KhoaPin --> VoHieu: sai PUK 5 lần
```

## Phát hành thẻ

```mermaid
sequenceDiagram
    participant PM as Phần mềm
    participant The as Thẻ
    PM->>The: GET_STATUS
    The-->>PM: thẻ trắng
    PM->>The: ISSUE_INIT (mã thẻ, PIN, PUK)
    Note over The: sinh cặp khóa RSA
    PM->>The: SET_SCHOOL_KEY
    PM->>The: GET_PUBLIC_KEY
    PM->>The: WRITE_DATA hồ sơ 112 byte
    loop từng khối 240 byte
        PM->>The: WRITE_DATA ảnh
    end
    PM->>The: WRITE_DATA chốt độ dài ảnh
    PM->>The: ISSUE_FINISH
    The-->>PM: 9000, thẻ sang Hoạt động
```

## Nhập PIN rồi xem hồ sơ

```mermaid
sequenceDiagram
    participant PM as Phần mềm
    participant The as Thẻ
    PM->>The: READ_DATA
    The-->>PM: 6982 (chưa nhập PIN)
    PM->>The: VERIFY_PIN sai
    The-->>PM: 63C2 (còn 2 lần)
    PM->>The: VERIFY_PIN đúng
    The-->>PM: 9000, số lần về lại 3
    PM->>The: READ_DATA hồ sơ, ảnh
    The-->>PM: dữ liệu + 9000
```

## Kịch bản demo

Chuẩn bị: chạy `chay-demo.bat`, để một ảnh JPG sẵn trên màn hình nền.

1. Chọn `the-A`, bấm **Cắm thẻ**. Trạng thái: *Chưa phát hành*.
2. **Phát hành thẻ:** điền thông tin, chọn ảnh, chủ thẻ đặt PIN `123456`. Ghi lại **PUK** hiện ở bước 4.
3. **Rút thẻ**, cắm lại, vào **Hồ sơ trên thẻ**, bấm *Đọc từ thẻ*: thẻ từ chối, `6982`.
4. **Nhập PIN** đúng, quay lại hồ sơ: hiện thông tin và ảnh đọc từ thẻ.
5. **Đổi PIN** sang `654321`. Nhập PIN cũ bị từ chối (`63C2`), PIN mới dùng được.
6. Nhập sai 3 lần: *còn 2*, *còn 1*, hết lượt. Thẻ chuyển *Khóa PIN*, PIN đúng cũng trả `6983`.
7. **Mở khóa bằng PUK**, đặt PIN mới, đọc lại hồ sơ: dữ liệu còn nguyên.

Suốt buổi, nhật ký APDU ở cuối màn hình chạy song song; PIN và PUK luôn hiện `**`.

## Bảng test case

| Mã | Bước | Kết quả mong đợi | Bài kiểm thử tự động |
|---|---|---|---|
| TC01 | Nhập sai PIN lần 1 | `63C2`, màn hình báo còn 2 lần | `PinTest.saiBaLanThiKhoa` |
| TC02 | Nhập sai đủ 3 lần | lần 3 trả `63C0`, từ lần sau trả `6983`, thẻ *Khóa PIN* | `PinTest.saiBaLanThiKhoa` |
| TC03 | Đọc hồ sơ khi chưa nhập PIN | `6982`, không lộ byte nào | `ProfileTest.docPhaiCoPin` |
| TC04 | Mở khóa bằng PUK, dùng PIN mới | `9000`, hồ sơ còn nguyên | `PinTest.moKhoaBangPuk` |
| TC05 | Sai PIN rồi rút thẻ, cắm lại | số lần còn lại không được đầy lại | `PinTest.rutTheKhongLamMoiSoLanThu` |
| TC06 | Nhập PIN đúng rồi rút thẻ | phải nhập lại PIN | `PinTest.phienPinDongKhiRutTheDangXuatHoacNhapSai` |
| TC07 | Đổi PIN | PIN cũ bị từ chối, PIN mới dùng được | `PinTest.doiPin` |
| TC08 | Sai PUK 5 lần | thẻ vô hiệu vĩnh viễn | `PinTest.saiPukNamLanThiVoHieu` |
| TC09 | Phát hành lại thẻ đã phát hành | `6985` | `CanteenAppletTest.daPhatHanhThiTuChoiMoiLenhPhatHanh` |
| TC10 | Kết thúc phát hành khi chưa có hồ sơ | `6985`, thẻ vẫn trắng | `CanteenAppletTest.phaiDungThuTu` |
| TC11 | Ghi rồi đọc ảnh 1 đến 8192 byte | giống từng byte | `ProfileTest.ghiRoiDocLaiDungTungByte` |
| TC12 | Rút thẻ lúc đang ghi ảnh | thẻ báo không có ảnh, không hiện ảnh hỏng | `ProfileTest.rutTheGiuaLucGhiAnh` |
| TC13 | Có PIN nhưng tự gửi lệnh sửa hồ sơ, ảnh | `6985` | `ProfileTest.ghiPhaiSauInitVaTruocFinish` |
| TC14 | Rút thẻ khi đang xem hồ sơ | thông tin biến mất khỏi màn hình | `DesktopFlowTest.rutTheThiManHinhXoaThongTinCaNhan` |
| TC15 | Trọn kịch bản demo ở trên | mọi bước đúng, nhật ký không lộ PIN | `DesktopFlowTest.kichBanDemoDot1` |

## Hạn chế nên tự nêu khi báo cáo

- Hồ sơ và ảnh trên thẻ **chưa mã hóa**. Đợt 1 chỉ có PIN chặn việc đọc; đọc trộm được bộ nhớ chip là thấy hết.
- PIN đi từ máy tính xuống thẻ dạng rõ, nên giả định máy tính và đầu đọc là tin cậy.
- PUK chỉ hiện một lần và chưa lưu ở đâu. Đợt 2 lưu bản mã hóa vào CSDL.
