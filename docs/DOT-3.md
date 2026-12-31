# Đợt 3: ví tiền, bán hàng, đối soát, báo cáo

| Yêu cầu | Phần trên thẻ | Phần trên máy tính |
|---|---|---|
| F8 Nạp tiền | TOPUP: đòi PIN, chữ ký trường, đúng counter | `MoneyService.topUp`, màn **Nạp tiền, hạn mức** |
| F9 Thanh toán, biên nhận ký số | PAY: kiểm PIN, số dư, hạn mức; ký biên nhận bằng khóa riêng của thẻ | `MoneyService.pay`, `WalletService` kiểm chữ ký |
| F10 Số dư, lịch sử | GET_BALANCE, GET_HISTORY; ví và 10 bản ghi mã hóa AES | màn **Ví của tôi**: 10 dòng trên thẻ, lịch sử đầy đủ trong CSDL, biểu đồ tuần |
| F11 Hạn mức mỗi ngày | SET_LIMIT: hạ chỉ cần PIN, nâng phải có chữ ký trường | **Ví của tôi** để hạ, **Nạp tiền, hạn mức** để nâng |
| F12 Bán hàng | – | màn **Bán hàng**, **Thực đơn**, **Nhân viên**; đăng nhập, phân quyền (`Access`) |
| F13 Cấp lại thẻ giữ số dư | TERMINATE, TOPUP | `IssuanceService` tự chuyển tiền; `Backend.terminate` |
| F14 Đối soát, báo cáo | counter, lịch sử | `Ledger`, `ReportService`, màn **Báo cáo**, xuất Excel |

## Một lần trả tiền đi qua những đâu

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

Ghi sổ **trước** khi gửi lệnh, nên hỏng ở bước nào lần sau cũng dò ra được:

| Hỏng lúc nào | Trong sổ | Lần sau |
|---|---|---|
| Thẻ từ chối (`9401`, `9403`…) | FAILED ngay | – |
| Mất kết nối trước khi lệnh tới thẻ | PENDING | lịch sử trên thẻ không có → FAILED, tính tiền lại |
| Mất kết nối sau khi thẻ đã trừ | PENDING | lịch sử trên thẻ có đúng counter, đúng số tiền → CONFIRMED, **không trừ lần hai** |
| CSDL chết sau khi thẻ đã trừ | PENDING | biên nhận nằm trong file `bien-nhan-cho.txt`, CSDL chạy lại là ghi nốt, còn nguyên chữ ký |

## Đối soát

`Ledger.reconcile` chạy sau mỗi lần nhập PIN đúng và trước mọi lệnh làm counter tăng. **Tiền thật nằm trên thẻ, sổ chép
lại.** Lệch nhau thì sửa sổ theo thẻ và để lại dòng đỏ trong nhật ký.

1. Ghi nốt biên nhận đang nằm trong file chờ.
2. Counter trên thẻ **nhỏ hơn** trong sổ: bộ nhớ thẻ bị khôi phục về bản cũ. Dừng, giữ thẻ lại.
3. Từng giao dịch PENDING: tìm trong lịch sử trên thẻ, thành CONFIRMED hoặc FAILED.
4. Thẻ có giao dịch mà sổ không biết: chép vào sổ, báo động.
5. Số dư hoặc counter vẫn lệch: báo động.
6. Lưu số dư, counter mới nhất vào `cards`.

## Ai được làm gì

`Access.require` nằm trong từng dịch vụ. Giấu nút trên màn hình chỉ cho gọn, không phải là phân quyền.

| Việc | Quản trị | Thu ngân | Chủ thẻ (không đăng nhập) |
|---|---|---|---|
| Bán hàng | có | có | |
| Nạp tiền, nâng hạn mức, phát hành, sửa hồ sơ, xem PUK | có | | |
| Báo mất, vô hiệu, thực đơn, nhân viên, báo cáo | có | | |
| Xem ví, hạ hạn mức, đổi PIN, đổi SĐT | có PIN của thẻ | có PIN của thẻ | có PIN của thẻ |

Không có tài khoản mặc định. Lần mở đầu tiên phần mềm bắt tạo tài khoản quản trị. Quên mật khẩu quản trị duy nhất thì
phải xóa dòng của nó trong bảng `staff`; bảng trống thì phần mềm lại cho tạo mới.

## Bảng dữ liệu thêm ở đợt 3

```mermaid
erDiagram
    cards ||--o{ transactions : "có"
    staff ||--o{ transactions : "thực hiện"
    transactions ||--o| orders : "của hóa đơn"
    staff ||--o{ orders : "bán"
    orders ||--|{ order_items : "gồm"
    menu_items ||--o{ order_items : "là món"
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
```

`cards` có thêm cột `last_balance` và trạng thái `TERMINATED`. CSDL tạo từ đợt 2 mở bằng bản này thì tự thêm cột, thẻ cũ
trong sổ còn nguyên. Nhưng **thẻ ảo và thẻ thật đang chạy applet 1.2 phải nạp applet 1.3 rồi phát hành lại**.

## Kịch bản demo

Chạy `chay-demo.bat`. Bước 1 đến 3 là quản trị, từ bước 4 là thu ngân.

1. Lần đầu: tạo tài khoản `quantri`. Màn **Nhân viên**: thêm `lan`, quyền Thu ngân.
2. Cắm `the-A`, phát hành cho **CT070244 · Nguyễn Văn An**, có ảnh, PIN `123456`.
3. **Nạp tiền, hạn mức**: nhập PIN, nạp 200.000. Thẻ kiểm chữ ký trường rồi ký lại biên nhận.
4. Đăng xuất, đăng nhập `lan`: chỉ còn màn Bán hàng. Chọn cơm gà, 2 trà đá → **Thanh toán bằng thẻ** → chủ thẻ nhập PIN →
   nhìn ảnh → **Trừ 40.000 đ** → hóa đơn.
5. Chọn 2 cơm sườn (70.000): màn hình báo trước là vượt hạn mức, bấm trừ thì **thẻ** từ chối `9403`.
6. **Nhập PIN** rồi **Ví của tôi**: số dư, đã chi hôm nay, lịch sử đọc từ thẻ. Hạ hạn mức xuống 50.000; thử gõ 500.000: `9404`.
7. **Thử tấn công thẻ → Tự nạp 1.000.000 đ**: đúng PIN mà vẫn `9404`. **Gửi lại lệnh nạp cũ**: chữ ký thật nhưng counter cũ, `9405`.
8. Đăng nhập lại `quantri`, **Quản lý thẻ → Báo mất** thẻ của An, cắm thẻ trắng `the-B`, phát hành lại cho An: tiền tự sang.
9. Cắm lại `the-A`: nhãn **Đã thay**, bị chặn. **Vô hiệu thẻ đang cắm** (bấm hai lần).
10. **Báo cáo**: doanh thu, món bán chạy, ca thu ngân, nhật ký. **Xuất Excel**.

## Bảng test case

| Mã | Bước | Kết quả mong đợi | Bài kiểm thử tự động |
|---|---|---|---|
| TC31 | Nạp 200, trả 40 | số dư 160, sổ và thẻ khớp | `MoneyTest.napRoiMuaCom` |
| TC32 | Nạp không có chữ ký trường | `9404`, tiền không đổi | `WalletTest.khongTuNapTienDuoc` |
| TC33 | Gửi lại lệnh nạp cũ | `9405` | `WalletTest.phatLaiLenhNapCu` |
| TC34 | Trả quá số dư, quá hạn mức | `9401`, `9403`, tiền không đổi | `WalletTest.khongDuSoDuHoacVuotHanMuc` |
| TC35 | Sang ngày mới; vặn lùi đồng hồ | ngày mới tính lại từ 0, lùi ngày thì không | `WalletTest.sangNgayMoiTinhLaiVanLuiDongHoThiKhong` |
| TC36 | Tự nâng hạn mức | `9404` | `WalletTest.haHanMucTuDoNangPhaiCoChuKy` |
| TC37 | Sửa số tiền trong sổ rồi kiểm lại chữ ký | chữ ký không khớp nữa | `MoneyTest.bienNhanTrongSoKiemLaiDuoc` |
| TC38 | Sửa số dư trên đường truyền | phần mềm từ chối biên nhận | `MoneyTest.bienNhanBiSuaTrenDuongTruyen` |
| TC39 | Rút thẻ ngay sau khi thẻ trừ tiền | không trừ lần hai, vẫn có hóa đơn | `MoneyTest.rutTheSauKhiDaTruTien`, `DesktopFlowTest.rutTheDungLucTruTien` |
| TC40 | Mất kết nối trước khi lệnh tới thẻ | giao dịch hủy, trả lại được | `MoneyTest.rutTheTruocKhiTruTien` |
| TC41 | CSDL chết sau khi thẻ trừ tiền | biên nhận cất ra file, mở lại là vào sổ | `MoneyTest.csdlChetGiuaChung…` |
| TC42 | Có người nạp tiền ngoài phần mềm bằng khóa trường | chép vào sổ, báo động | `MoneyTest.giaoDichLaDuocChepVaoSoVaBaoDong` |
| TC43 | Counter trên thẻ tụt lùi | giữ thẻ, không giao dịch | `MoneyTest.counterTutThiGiuThe` |
| TC44 | Thẻ hết hạn | không trả được, vẫn nạp được | `MoneyTest.theHetHanKhongMuaDuocNhungVanNapDuoc` |
| TC45 | Báo mất rồi cấp lại | tiền sang thẻ mới đúng một lần, thẻ cũ bị chặn | `MoneyTest.capLaiTheThiTienTheoSang` |
| TC46 | Vô hiệu thẻ | chip không nhận lệnh nữa | `MoneyTest.voHieuRoiCapLai` |
| TC47 | Thu ngân thử làm việc của quản trị | bị chặn ở dịch vụ | `MoneyTest.thuNganChiBanHang` |
| TC48 | Báo cáo, xuất Excel | số khớp với sổ | `MoneyTest.baoCaoVaExcel` |
| TC49 | Mở CSDL của đợt 2 | tự thêm cột, dữ liệu còn nguyên | `MoneyTest.moCsdlCuaDotHai` |
| TC50 | Trọn kịch bản demo ở trên | mọi bước đúng | `DesktopFlowTest.kichBanDemoDot3` |

## Chỗ khác với bản đặc tả

- **Không có cột `daily_limit` trong CSDL.** Hạn mức nằm trên thẻ và thẻ là bên kiểm; chép thêm một bản chỉ sinh ra lệch.
- **Xuất Excel không dùng Apache POI.** File `.xlsx` là zip chứa XML, `XlsxWriter` tự ghi khoảng 100 dòng code, khỏi kéo
  thêm thư viện nặng.
- **Thẻ ký biên nhận trước khi ghi EEPROM.** Ký hỏng thì chưa có gì đổi; ghi xong mới trả lời.
- **SET_LIMIT nằm trong ví**, dùng chung bản mã với số dư, nên hạn mức cũng được mã hóa.

## Hạn chế nên tự nêu khi báo cáo

- **Ngày do máy tính đưa cho thẻ**, vì thẻ không có đồng hồ. Máy bán hàng vặn tiến đồng hồ thì hạn mức được tính lại.
  Vặn lùi thì không, thẻ chỉ nhận ngày mới hơn.
- Máy bán hàng độc hại có thể trừ số tiền khác số hiện trên màn hình. Thẻ không có màn hình nên không chống được việc này.
- Thẻ mất đúng lúc đang có giao dịch treo thì không ai biết thẻ đã trừ chưa. Khi cấp lại, phần mềm chuyển số dư trong sổ và
  để lại dòng đỏ để phòng quản lý kiểm lại.
- Khóa của trường lộ thì ai cũng nạp được tiền. Đối soát phát hiện được, nhưng chỉ sau khi đã xảy ra.
- jCardSim không hoàn tác giao dịch khi rút thẻ. Kịch bản "mất điện đúng lúc đang ghi" phải thử trên JCIDE hoặc thẻ thật.
- Chữ ký RSA-1024 + SHA-1 là giới hạn của Java Card 2.2.2.
