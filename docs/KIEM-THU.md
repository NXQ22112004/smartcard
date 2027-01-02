# Kiểm thử

Sản phẩm có hai lớp kiểm thử: **làm bằng tay** theo mục 1 để hiểu và để demo, và **182 bài tự động** ở mục 2 để chắc chắn
sau mỗi lần sửa code. Câu trong ngoặc kép là câu phần mềm hiện ra.

## 1. Kiểm thử bằng tay từng chức năng

**Chuẩn bị:** chạy `chay-demo.bat`. Muốn số liệu giống hệt bên dưới thì bắt đầu với thư mục dữ liệu trống: đóng phần mềm,
xóa thư mục `the-can-tin` trong thư mục người dùng, đóng rồi mở lại hộp thẻ ảo. **Làm theo đúng thứ tự từ trên xuống**,
vì bước sau dùng kết quả của bước trước. F15 đứng đầu vì phải đăng nhập mới làm được việc khác.

### F15. Đăng nhập, phân quyền

Mỗi người chỉ làm được đúng việc của mình.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F15.1 | Mở phần mềm lần đầu | Màn **Tạo tài khoản quản trị đầu tiên**. Không có mật khẩu mặc định |
| F15.2 | Tên `quantri`, mật khẩu chỉ 7 ký tự, bấm nút | “Mật khẩu phải có ít nhất 8 ký tự” |
| F15.3 | Đặt lại mật khẩu đủ 8 ký tự, gõ hai lần | “Xin chào quantri, bạn đang dùng quyền Quản trị.” Menu hiện đủ các nhóm |
| F15.4 | Màn **Nhân viên**: thêm `lan`, quyền Thu ngân | “Đã thêm tài khoản lan” |
| F15.5 | Đăng xuất, đăng nhập `quantri` với mật khẩu sai | “Sai tên đăng nhập hoặc mật khẩu” |
| F15.6 | Đăng nhập `lan` | Nhóm QUẢN TRỊ biến mất, chỉ còn Bán hàng và các màn của chủ thẻ. Xem xong thì đăng xuất, vào lại `quantri` |

### F1. Phát hành thẻ

Biến thẻ trắng thành thẻ của một người: hồ sơ, ảnh, PIN, khóa riêng.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F1.1 | Chưa cắm thẻ, bấm **Tiếp tục** | “Hãy cắm một thẻ trắng trước” |
| F1.2 | Ở **Khay thẻ ảo** chọn `the-A`, bấm **Cắm thẻ** | Nhãn **Chưa phát hành**, dòng “Sẵn sàng phát hành” |
| F1.3 | Để trống, bấm **Tiếp tục** | “Chưa nhập Mã SV” |
| F1.4 | Ô **Có trong CSDL** chọn CT070244 · Nguyễn Văn An, sửa ngày sinh thành `31/02/2004`, bấm **Tiếp tục** | “Ngày sinh phải có dạng ngày/tháng/năm, ví dụ 05/09/2004”. Sửa lại `22/11/2004`, đi tiếp |
| F1.5 | Chọn một ảnh JPG hoặc PNG bất kỳ | Ảnh tự cắt và nén, dòng dưới ảnh ghi số byte (không quá 8192) và số khối |
| F1.6 | Nhập PIN `123456`, nhập lại `123457` | “Hai lần nhập PIN không giống nhau” |
| F1.7 | Nhập lại đúng `123456`, bấm **Phát hành thẻ** | “Phát hành xong. Thẻ đã chuyển sang Hoạt động.” Nhãn **Hoạt động**, **Thẻ thật**. Ghi lại PUK 8 số |
| F1.8 | Bấm **Phát hành thẻ khác**, chọn một người, bấm **Tiếp tục** khi vẫn cắm `the-A` | “Thẻ đang cắm đã phát hành. Rút ra và cắm một thẻ trắng.” |

### F2. PIN và giới hạn số lần sai

Nhặt được thẻ cũng không dùng được, và không ngồi thử lần lượt được.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F2.1 | Mở **Ví của tôi** khi chưa nhập PIN | Chỉ thấy khung nhập PIN, chưa có số liệu nào |
| F2.2 | Màn **Nhập PIN**, gõ `000000` | “Sai mã, còn 2 lần thử (thẻ trả 63C2)” |
| F2.3 | Bấm **Rút thẻ**, rồi **Cắm thẻ** lại | Vẫn “PIN còn 2 lượt”: cắm lại không được thêm lượt |
| F2.4 | Gõ `123456` | “PIN đúng…”, nhãn **Đã nhập PIN**, số lượt về lại 3 |
| F2.5 | Rút thẻ, cắm lại | Phải nhập PIN lại từ đầu |

### F3. Đổi PIN

Lộ PIN thì đổi, dữ liệu trên thẻ không phải ghi lại.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F3.1 | Màn **Đổi PIN**: PIN cũ `999999`, PIN mới `654321` | “Sai mã, còn 2 lần thử”. Gõ sai PIN cũ cũng mất lượt |
| F3.2 | PIN cũ `123456`, PIN mới `654321`, bấm **Đổi PIN** | “Đã đổi PIN. PIN cũ không còn dùng được, lần sau hãy nhập PIN mới.” |
| F3.3 | Màn **Nhập PIN**: gõ `123456`, rồi gõ `654321` | PIN cũ bị từ chối, PIN mới mở được phiên |
| F3.4 | Bấm **Đóng phiên PIN** | “Đã đóng phiên PIN”, khung nhập PIN hiện lại |

### F4. Mở khóa bằng PUK

Quên PIN thì không mất thẻ, nhưng phải đến phòng quản lý.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F4.1 | Gõ sai PIN 3 lần liền | Còn 2, còn 1, rồi “Sai mã và đã hết lượt thử (thẻ trả 63C0)”. Nhãn **Khóa PIN** |
| F4.2 | Gõ PIN đúng `654321` | Vẫn bị từ chối: “Thẻ đang bị khóa PIN…” (`6983`) |
| F4.3 | **Mở khóa bằng PUK**: PUK `00000000`, PIN mới `123456` | “Sai mã, còn 4 lần thử”, màn hình nhắc “Hết lượt là thẻ vô hiệu vĩnh viễn.” |
| F4.4 | Bấm **Lấy từ CSDL**, đặt PIN mới `123456`, bấm **Mở khóa** | “Đã mở khóa và đặt PIN mới. Dữ liệu trên thẻ còn nguyên.” PIN 3 lượt, PUK 5 lượt |
| F4.5 | Với một thẻ thử khác (**Thêm thẻ trắng**, phát hành cho người khác): gõ sai PUK 5 lần | Nhãn **Vô hiệu**. Cắm lại: “Thẻ này đã bị vô hiệu vĩnh viễn”. Xong thì cắm lại `the-A` |

### F5. Mã hóa dữ liệu trên thẻ

Đọc trộm được bộ nhớ chip cũng chỉ thấy byte lộn xộn.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F5.1 | Chưa nhập PIN. **Thử tấn công thẻ** → **Đọc trộm, không cần PIN** | “Đọc được mà không cần PIN, nhưng chỉ thấy dữ liệu đã mã hóa” |
| F5.2 | Bấm **Đọc bình thường, phải có PIN** | “Thẻ từ chối vì chưa nhập PIN (thẻ trả 6982)” |
| F5.3 | Nhập PIN, quay lại bấm cả hai nút | Cột phải đọc được mã SV, tên, lớp; cột trái vẫn là bản mã |
| F5.4 | Chụp màn hình cột trái. Đổi PIN sang số khác, đọc trộm lại rồi so | Bản mã không đổi byte nào: đổi PIN chỉ bọc lại khóa. So xong thì đổi PIN về `123456` |

### F6. Xem và cập nhật thông tin

Chủ thẻ tự đổi SĐT; lớp, khoa, hạn thẻ phải do trường ký.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F6.1 | **Hồ sơ trên thẻ**, nhập PIN nếu được hỏi | Hiện ảnh và thông tin **đọc từ thẻ** |
| F6.2 | **Đổi SĐT** thành `12345`, rồi thành `0355998877` | Lần đầu: “SĐT phải có 10 chữ số và bắt đầu bằng 0”. Lần sau: “Đã đổi SĐT trên thẻ và trong CSDL…” |
| F6.3 | **Sửa hồ sơ**: bấm **Ký và ghi xuống thẻ** ngay, rồi đổi lớp thành `AT19A` và bấm lại | Lần đầu: “Chưa có gì thay đổi”. Lần sau: “Thẻ đã kiểm chữ ký của trường và ghi hồ sơ mới…” |
| F6.4 | Đang xem hồ sơ thì bấm **Rút thẻ** | Thông tin biến mất, khung nhập PIN hiện lại. Cắm lại `the-A` |

### F7. Nhận ra thẻ giả

Chép được mã thẻ nhưng không chép được khóa riêng nằm trong chip.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F7.1 | Đang cắm `the-A`. **Thử tấn công thẻ** → **Làm và cắm thẻ giả** | Nhãn đỏ **THẺ GIẢ**, báo thẻ mang mã của Nguyễn Văn An nhưng không có khóa riêng |
| F7.2 | Nhập PIN `123456` trên thẻ giả | Vẫn bị chặn: phần mềm không gửi lệnh nào nữa |
| F7.3 | Cắm lại `the-A` | Nhãn **Thẻ thật**. Dòng thẻ giả nằm trong nhật ký ở màn **Báo cáo** |

### F8. Nạp tiền

Chỉ trường cộng được tiền; biết PIN cũng không tự nạp được.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F8.1 | **Nạp tiền, hạn mức**, chủ thẻ nhập PIN. Thử `20.500`, rồi `6.000.000` | “Số tiền phải chẵn nghìn đồng”, “Số tiền phải từ 1.000 đ đến 5.000.000 đ” |
| F8.2 | Bấm **200.000**, rồi **Ký và nạp tiền** | “Đã cộng 200.000 đ vào thẻ. Thẻ tự đóng phiên PIN.” Phiếu ghi số dư mới và “Chữ ký hợp lệ” |
| F8.3 | Nhập PIN. **Thử tấn công thẻ** → **Tự nạp 1.000.000 đ** | “Thiếu chữ ký của trường, hoặc chữ ký không hợp lệ (TOPUP, 9404)” |
| F8.4 | Bấm **Gửi lại lệnh nạp cũ** | “Lệnh cũ hoặc sai thứ tự (counter không khớp)” (`9405`). Số dư vẫn 200.000 |

### F9. Thanh toán và biên nhận ký số

Thẻ tự quyết định có trừ tiền không, trừ xong thì ký biên nhận.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F9.1 | Đăng nhập `lan`. **Bán hàng**: 1 cơm gà, 2 trà đá → **Thanh toán bằng thẻ** → PIN → nhìn ảnh → **Trừ 40.000 đ** | Hóa đơn 40.000 đ, số dư còn 160.000 đ, “Thẻ đã ký biên nhận, chữ ký hợp lệ.” Nhãn **Đã nhập PIN** tắt |
| F9.2 | **Khách tiếp theo**, chọn 6 cơm gà (180.000), nhập PIN, bấm trừ | Màn hình cảnh báo trước, rồi **thẻ** từ chối: “Số dư không đủ (PAY, 9401)”. Số dư giữ nguyên |
| F9.3 | Đang ở màn đối chiếu ảnh thì bấm **Rút thẻ** | Ảnh và tên biến mất, màn hình quay lại khung nhập PIN. Cắm lại thẻ, bấm **Quay lại**, bỏ hết món |

Rút thẻ **đúng lúc** thẻ đang trừ tiền thì tay người không canh được: lệnh chạy trong vài mili giây. Trường hợp này
chỉ kiểm được bằng bài tự động `DesktopFlowTest.rutTheDungLucTruTien`.

### F10. Số dư và lịch sử

Chủ thẻ tự xem, không cần nhân viên.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F10.1 | **Ví của tôi**, nhập PIN | Số dư 160.000, đã chi hôm nay 40.000, hạn mức 100.000. Lịch sử có 2 dòng: nạp 200.000, thanh toán 40.000 |
| F10.2 | Chọn **Đầy đủ, trong CSDL** | Vẫn đúng 2 dòng đó: sổ và thẻ khớp nhau. Biểu đồ tuần này 40k |

### F11. Hạn mức chi mỗi ngày

Lộ PIN thì kẻ gian cũng chỉ tiêu được một khoản nhỏ.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F11.1 | Vẫn là `lan`. **Bán hàng**: 2 cơm sườn (70.000), nhập PIN, bấm trừ | Cảnh báo “Vượt hạn mức hôm nay, thẻ sẽ từ chối.”, rồi thẻ trả “Vượt hạn mức chi tiêu hôm nay (PAY, 9403)” |
| F11.2 | **Ví của tôi** → **Tự hạ hạn mức**: gõ `500.000` | Thẻ từ chối: “Thiếu chữ ký của trường… (SET_LIMIT, 9404)” |
| F11.3 | Gõ `50.000` | “Hạn mức mới: 50.000 đ mỗi ngày…” |
| F11.4 | Đăng nhập `quantri`, **Nạp tiền, hạn mức**: đổi thành `300.000` | “Hạn mức mới: 300.000 đ mỗi ngày. Số đã chi hôm nay tính lại từ 0.” |

### F12. Thực đơn, giỏ hàng, hóa đơn

Đổi giá hôm nay không làm sai hóa đơn hôm qua.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F12.1 | **Thực đơn**: chọn Phở bò, giá mới `45.000`, lưu | “Đã lưu Phở bò. Hóa đơn cũ vẫn giữ giá lúc bán.” |
| F12.2 | Chọn Nước cam, bỏ dấu **Đang bán**, lưu. Mở **Bán hàng** | Phở bò 45.000 đ; Nước cam ghi “Tạm hết” và không bấm được |

### F13. Báo mất, cấp lại, vô hiệu

Mất thẻ không mất tiền, và thẻ cũ không dùng được nữa.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F13.1 | **Quản lý thẻ**: chọn thẻ của An, bấm **Báo mất** | Nhãn đỏ **Báo mất**: “Thẻ này đã được báo mất. Hãy giữ thẻ và báo phòng quản lý.” Nút đổi thành **Đã tìm thấy** |
| F13.2 | Bấm **Đã tìm thấy**, rồi lại **Báo mất** | “Đã bỏ báo mất cho thẻ của Nguyễn Văn An”, sau đó bị chặn trở lại |
| F13.3 | Cắm `the-B`, phát hành cho CT070244 · Nguyễn Văn An, PIN `246810` | “Đã chuyển 160.000 đ từ thẻ cũ sang.” **Ví của tôi** hiện 160.000 đ |
| F13.4 | Cắm lại `the-A` | Nhãn **Đã thay**: “…đã được cấp thẻ mới, thẻ này không dùng nữa” |
| F13.5 | **Quản lý thẻ** → **Vô hiệu thẻ đang cắm**, bấm hai lần | Lần đầu nút đổi thành “Bấm lần nữa để vô hiệu”. Lần sau: “Thẻ đã bị vô hiệu vĩnh viễn” |

### F14. Đối soát và báo cáo

Cuối ngày biết bán được bao nhiêu, và thẻ với sổ có khớp không.

| Bước | Làm gì | Phải thấy |
|---|---|---|
| F14.1 | **Báo cáo** | Doanh thu 40.000 đ, 1 hóa đơn, tiền nạp mới 200.000 đ. Nhật ký bên dưới có dòng thẻ giả, báo mất, vô hiệu |
| F14.2 | Bấm **Xuất Excel…**, mở file | Số trong Excel trùng với màn hình |
| F14.3 | Đóng phần mềm, sửa sổ bằng lệnh ở mục “Sửa trộm sổ”. Mở lại, đăng nhập, cắm `the-B`, nhập PIN `246810` | “Số dư trên thẻ là 160.000 đ, trong sổ là 999.000 đ”. Số cảnh báo ở **Báo cáo** tăng 1 |

**Sửa trộm sổ.** Đứng ở thư mục dự án, chạy một dòng này trong PowerShell khi phần mềm đã đóng (chỉ dùng với CSDL H2):

```powershell
java -cp libs\h2-2.2.220.jar org.h2.tools.Shell -url "jdbc:h2:file:~/the-can-tin/can-tin;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE" -sql "UPDATE transactions SET balance_after = 999 WHERE type = 'TRANSFER'"
```

## 2. Kiểm thử tự động

Bấm đúp `chay-kiem-thu.bat`, hoặc trong PowerShell:

```powershell
.\gradlew.bat cleanTest test
```

Mỗi phần in một dòng tổng, ví dụ `==> card-applet: 72/72 OK`. Chạy xong, báo cáo gộp nằm ở
`build\bao-cao-kiem-thu\index.html`: bấm vào tên lớp để xem từng bài, thời gian, và lý do nếu hỏng.

| Phần | Số bài | Kiểm cái gì |
|---|---|---|
| `card-api` | 15 | bảng lệnh, đổi dữ liệu sang byte, che PIN trong nhật ký |
| `card-applet` | 72 | applet chạy trong thẻ ảo: vòng đời, PIN, mã hóa, xác thực, ví |
| `card-link` | 7 | phát hành, PIN, hồ sơ qua API đầu đọc thẻ của Java |
| `card-host` | 11 | hộp thẻ ảo: nhiều thẻ, nhiều đầu đọc, mất kết nối |
| `canteen-desktop` | 77 | nghiệp vụ, CSDL, đối soát, và 14 bài tự bấm nút trên giao diện thật |

Chạy riêng một bài: `.\gradlew.bat :card-applet:test --tests *WalletTest.phatLaiLenhNapCu --rerun`

Chạy các bài có CSDL trên MySQL thay cho H2: đặt ba biến môi trường `CANTEEN_TEST_DB` (ví dụ
`jdbc:mysql://127.0.0.1:3306/thu_%d?createDatabaseIfNotExist=true&allowPublicKeyRetrieval=true`, `%d` để mỗi bài một CSDL
riêng), `CANTEEN_TEST_USER`, `CANTEEN_TEST_PASSWORD` rồi chạy `:canteen-desktop:test --tests *BackendTest --tests *MoneyTest`.

### Bảng test case theo chức năng

Các bài tiêu biểu, đủ dùng cho báo cáo. Danh sách đầy đủ nằm trong báo cáo gộp.

| Mã | Chức năng | Tình huống | Kết quả mong đợi | Bài kiểm thử |
|---|---|---|---|---|
| TC01 | F15 | CSDL chưa có nhân viên nào | bắt tạo quản trị trước | `MoneyTest.lanDauPhaiTaoQuanTri` |
| TC02 | F15 | Thu ngân gọi thẳng việc của quản trị | bị chặn ở dịch vụ, không chỉ ở nút | `MoneyTest.thuNganChiBanHang` |
| TC03 | F15 | Lưu mật khẩu | trong CSDL chỉ có bản băm BCrypt | `BackendTest.matKhauNhanVienChiLuuBanBam` |
| TC04 | F1 | Phát hành thiếu bước, sai thứ tự | `6985`, thẻ vẫn trắng | `CanteenAppletTest.phaiDungThuTu` |
| TC05 | F1 | Phát hành lại thẻ đã phát hành | mọi lệnh phát hành trả `6985` | `CanteenAppletTest.daPhatHanhThiTuChoiMoiLenhPhatHanh` |
| TC06 | F1 | Ghi rồi đọc ảnh dài từ 1 đến 8192 byte | giống từng byte | `ProfileTest.ghiRoiDocLaiDungTungByte` |
| TC07 | F1 | Rút thẻ lúc đang ghi ảnh | thẻ còn trắng, làm lại từ đầu được | `ProfileTest.rutTheGiuaLucGhiAnh` |
| TC08 | F1 | Tắt phần mềm ngay sau khi thẻ ghi xong | lần cắm sau sổ tự hoàn tất | `BackendTest.tatMayNgaySauKhiThePhatHanh` |
| TC09 | F1 | Phát hành hỏng giữa chừng | CSDL không để lại dòng thừa | `BackendTest.phatHanhHongThiKhongDeLaiRac` |
| TC10 | F2 | Sai 1, 2, 3 lần, rồi thử lần 4 | `63C2`, `63C1`, `63C0`, `6983` | `PinTest.saiBaLanThiKhoa` |
| TC11 | F2 | Sai PIN rồi rút thẻ, cắm lại | số lượt giữ nguyên | `PinTest.rutTheKhongLamMoiSoLanThu` |
| TC12 | F2 | Rút thẻ, đăng xuất, hoặc gõ sai | phiên PIN đóng | `PinTest.phienPinDongKhiRutTheDangXuatHoacNhapSai` |
| TC13 | F2 | Soát RAM của thẻ sau mỗi lệnh | không còn dấu vết PIN | `PinTest.ramKhongConPinSauMoiLenh` |
| TC14 | F2 | Ghi nhật ký APDU | PIN và PUK luôn hiện `**` | `ContractTest.nhatKyChePinVaPuk` |
| TC15 | F3 | Đổi PIN rồi thử cả hai | cũ bị từ chối, mới dùng được | `PinTest.doiPin` |
| TC16 | F3 | Gõ sai PIN cũ khi đổi | tính vào số lượt thử | `PinTest.doiPinSaiPinCuCungTinhLuotThu` |
| TC17 | F3 | So bản mã trước và sau khi đổi PIN | không đổi, chỉ khóa được bọc lại | `EncryptionTest.doiPinChiBocLaiKhoa` |
| TC18 | F4 | Khóa PIN rồi mở bằng PUK | PIN mới dùng được, đủ 3 lượt | `PinTest.moKhoaBangPuk` |
| TC19 | F4 | Quên PIN nhưng thẻ chưa khóa | dùng PUK đặt lại được luôn | `PinTest.quenPinThiDungPukDuChuaBiKhoa` |
| TC20 | F4 | Sai PUK 5 lần | vô hiệu, PUK đúng cũng không cứu được | `PinTest.saiPukNamLanThiVoHieu` |
| TC21 | F4 | Mở khóa rồi đọc hồ sơ, ảnh | dữ liệu còn nguyên | `EncryptionTest.moKhoaBangPukVanDocDuocDuLieu` |
| TC22 | F4 | Chép PUK đã mã hóa sang dòng của thẻ khác trong CSDL | không mở được | `BackendTest.pukCatKinVaGanVoiMaThe` |
| TC23 | F5 | Soát toàn bộ EEPROM đọc thô | không có khối nào trùng bản rõ | `EncryptionTest.eepromKhongConChuNaoDocDuoc` |
| TC24 | F5 | Tự giải mã bằng thư viện Java từ PIN và từ PUK | ra đúng hồ sơ và ảnh | `EncryptionTest.mayTinhTinhLaiRaDungHoSo` |
| TC25 | F5 | Hai thẻ cùng một hồ sơ | bản mã khác nhau | `EncryptionTest.cungNoiDungMaHoaRaKhacNhau` |
| TC26 | F5 | Đóng phiên PIN | khóa trong RAM bị xóa | `EncryptionTest.dongPhienLaMatKhoaTrongRam` |
| TC27 | F6 | Đọc hồ sơ khi chưa nhập PIN | `6982`, không lộ byte nào | `ProfileTest.docPhaiCoPin` |
| TC28 | F6 | Sửa hồ sơ thiếu PIN, thiếu chữ ký | `6982`, `6700` | `ProfileTest.ghiPhaiSauInitVaTruocFinish` |
| TC29 | F6 | Chữ ký sai, hoặc ký cho thẻ khác | `9404`, hồ sơ giữ nguyên | `CardAuthTest.chuKyKhongKhopThiGiuNguyenHoSo` |
| TC30 | F6 | Gửi lại lệnh sửa cũ | `9404` vì counter đã tăng | `CardAuthTest.khongGuiLaiDuocLenhSuaCu` |
| TC31 | F6 | Sửa hồ sơ trên phần mềm | thẻ và CSDL cùng đổi | `BackendTest.suaHoSoGhiCaTheLanCsdl` |
| TC32 | F6 | Rút thẻ khi đang xem | thông tin biến mất khỏi màn hình | `DesktopFlowTest.rutTheThiManHinhXoaThongTinCaNhan` |
| TC33 | F7 | Thẻ thật trả lời số ngẫu nhiên | chữ ký khớp, câu trả lời cũ không dùng lại được | `CardAuthTest.theThatTraLoiDung` |
| TC34 | F7 | Thẻ giả chép mã thẻ | bị chặn mọi thao tác, ghi nhật ký | `BackendTest.theGiaChepMaThe` |
| TC35 | F7 | Kiểm thẻ thật xong tráo thẻ giả vào | phiên mới bị kiểm lại, chặn | `BackendTest.traoTheGiuaChung` |
| TC36 | F7 | CSDL không kết nối được | báo lỗi rõ, không thao tác với thẻ | `DesktopFlowTest.csdlLoiThiBaoRoVaChanThaoTac` |
| TC37 | F8 | Nạp 200, trả 40 | số dư 160, sổ và thẻ khớp | `MoneyTest.napRoiMuaCom` |
| TC38 | F8 | Nạp không có chữ ký trường | `9404`, tiền không đổi | `WalletTest.khongTuNapTienDuoc` |
| TC39 | F8 | Gửi lại lệnh nạp cũ | `9405` | `WalletTest.phatLaiLenhNapCu` |
| TC40 | F8 | Nạp quá 5 triệu | `9402` | `WalletTest.khongVuotTranVi` |
| TC41 | F8 | Rút thẻ ngay sau khi thẻ cộng tiền | lần cắm sau sổ ghi đúng một lần | `MoneyTest.rutTheSauKhiDaNapTien` |
| TC42 | F9 | Trả quá số dư, quá hạn mức | `9401`, `9403`, tiền không đổi | `WalletTest.khongDuSoDuHoacVuotHanMuc` |
| TC43 | F9 | Sửa số tiền trong sổ rồi kiểm lại chữ ký | không khớp nữa | `MoneyTest.bienNhanTrongSoKiemLaiDuoc` |
| TC44 | F9 | Sửa số dư trên đường truyền | phần mềm từ chối biên nhận | `MoneyTest.bienNhanBiSuaTrenDuongTruyen` |
| TC45 | F9 | Rút thẻ ngay sau khi thẻ trừ tiền | không trừ lần hai, vẫn có hóa đơn | `DesktopFlowTest.rutTheDungLucTruTien` |
| TC46 | F9 | Mất kết nối trước khi lệnh tới thẻ | giao dịch hủy, trả lại được | `MoneyTest.rutTheTruocKhiTruTien` |
| TC47 | F9 | CSDL chết sau khi thẻ trừ tiền | biên nhận cất ra file, mở lại là vào sổ | `MoneyTest.csdlChetGiuaChungRoiMoLaiPhanMem` |
| TC48 | F9 | Thẻ hết hạn | không trả được, vẫn nạp được | `MoneyTest.theHetHanKhongMuaDuocNhungVanNapDuoc` |
| TC49 | F10 | Làm 11 giao dịch | thẻ giữ 10 giao dịch mới nhất | `WalletTest.lichSuGiuMuoiGiaoDichMoiNhat` |
| TC50 | F10 | Đọc thô ví và lịch sử | đã mã hóa | `WalletTest.viVaLichSuDaMaHoa` |
| TC51 | F10 | Cộng chi tiêu theo tuần | đúng tuần, tính từ thứ Hai | `MoneyTest.chiTieuTheoTuan` |
| TC52 | F11 | Tự nâng hạn mức | `9404` | `WalletTest.haHanMucTuDoNangPhaiCoChuKy` |
| TC53 | F11 | Sang ngày mới; vặn lùi đồng hồ | ngày mới tính lại từ 0, lùi ngày thì không | `WalletTest.sangNgayMoiTinhLaiVanLuiDongHoThiKhong` |
| TC54 | F11 | Thẻ bị máy sai đồng hồ ghi ngày tương lai | trường đặt lại hạn mức là cứu được | `WalletTest.truongCuuTheBiGhiNgayTuongLai` |
| TC55 | F12 | Thêm, sửa một món | màn Bán hàng đổi theo ngay | `DesktopFlowTest.suaThucDonThiManBanHangDoiTheo` |
| TC56 | F12 | Đổi giá món đã bán | hóa đơn cũ giữ giá cũ | `MoneyTest.suaThucDon` |
| TC57 | F12 | Giỏ trống, số tiền sai | từ chối trước khi chạm vào thẻ | `MoneyTest.soTienVaGioHangKhongHopLe` |
| TC58 | F13 | Báo mất rồi cấp lại | tiền sang thẻ mới đúng một lần, thẻ cũ bị chặn | `MoneyTest.capLaiTheThiTienTheoSang` |
| TC59 | F13 | Thẻ mất khi còn giao dịch treo | vẫn cấp lại được, để lại cảnh báo | `MoneyTest.theCuMatKhiConGiaoDichTreoThiBaoDong` |
| TC60 | F13 | Vô hiệu thẻ | chip không nhận lệnh nữa | `MoneyTest.voHieuRoiCapLai` |
| TC61 | F13 | Lệnh vô hiệu với chữ ký giả, chữ ký cho thẻ khác | `9404`, thẻ vẫn hoạt động | `CanteenAppletTest.chuKyGiaBiTuChoi` |
| TC62 | F14 | Số dư hoặc counter trong sổ bị sửa | báo động, sổ lấy lại số trên thẻ | `MoneyTest.lechSoDuVaCounterThiBaoDong` |
| TC63 | F14 | Nạp tiền ngoài phần mềm bằng khóa trường | chép vào sổ, báo động | `MoneyTest.giaoDichLaDuocChepVaoSoVaBaoDong` |
| TC64 | F14 | Counter trên thẻ tụt lùi | giữ thẻ, không giao dịch | `MoneyTest.counterTutThiGiuThe` |
| TC65 | F14 | Báo cáo, xuất Excel | số khớp với sổ | `MoneyTest.baoCaoVaExcel` |
| TC66 | chung | Phát hành, đổi PIN, khóa, mở khóa trên giao diện thật | mọi bước đúng, nhật ký không lộ PIN | `DesktopFlowTest.phatHanhDoiPinKhoaVaMoKhoa` |
| TC67 | chung | Đọc trộm, thẻ giả, sửa hồ sơ, báo mất trên giao diện thật | mọi bước đúng | `DesktopFlowTest.docTromTheGiaSuaHoSoVaBaoMat` |
| TC68 | chung | Nạp, bán, xem ví, báo cáo trên giao diện thật | mọi bước đúng | `DesktopFlowTest.napTienBanHangXemViVaBaoCao` |
| TC69 | chung | Hộp thẻ ảo bị tắt rồi mở lại | phần mềm báo rõ và nối lại được | `DesktopFlowTest.matCardHostRoiNoiLai` |
| TC70 | chung | Mở CSDL của bản chưa có ví tiền | tự thêm cột, dữ liệu còn nguyên | `MoneyTest.moCsdlCuaBanChuaCoVi` |
| TC71 | chung | So bảng lệnh trong `docs/APDU.md` với code | trùng từng mã lệnh | `ContractTest.taiLieuKhopVoiCode` |

## 3. Đã kiểm những gì, ở đâu

| Nội dung | Kết quả |
|---|---|
| 182 bài tự động, JDK 17 và JDK 21 | đạt |
| 52 bài có CSDL chạy lại trên MySQL 8.0 | đạt |
| Trọn mục 1, từng bước, trên giao diện thật với thẻ ảo (Linux) | đạt |
| Đầu đọc PC/SC ảo của hệ điều hành (Linux, vpcd): phát hành, PIN, hồ sơ, nạp, trả, hỏi - đáp RSA, vô hiệu | đạt |
| Bộ chuyển đổi và kiểm tra CAP của Java Card Kit 2.2.2 | 0 lỗi, 0 cảnh báo, applet khoảng 8,6 KB |
| Thẻ tham chiếu `cref` 2.2.2 của Oracle: 331 bước, 9 lần tắt nguồn giữa chừng | đạt, xem ghi chú |
| Cố ý sửa sai code ở 43 chỗ để xem bài kiểm thử có bắt được không | 36 chỗ bị bắt ngay; viết thêm bài cho 7 chỗ còn lại, sau đó bắt được hết |
| Windows, JCIDE, thẻ JCOP thật | **chưa thử** |

Ghi chú: `cref` không có RSA-1024 và không tạo được RSA, AES, SHA cùng lúc, nên phải chạy hai bản applet rút gọn: một bản
RSA-512 + AES, một bản SHA-256 + AES.
