# Bảng APDU – Thẻ căn tin trường

Phiên bản **1.0** (byte `10`). Đây là hợp đồng giữa applet và phần mềm. Muốn sửa phải báo cả nhóm, sửa cùng lúc
ba nơi (file này, `Commands.java`, `CanteenApplet.java`) và tăng `PROTOCOL_VERSION`.
Test `ContractTest` so mã lệnh trong file này với code, lệch là báo lỗi.

## 1. Quy ước chung

| Mục | Quy ước |
|---|---|
| AID package | `F0 43 41 4E 54 45 45 4E` (`F0` + chữ "CANTEEN") |
| AID applet | `F0 43 41 4E 54 45 45 4E 01` |
| CLA | `80` cho mọi lệnh của thẻ căn tin; SELECT dùng `00` |
| P1 P2 | `00 00` nếu bảng không ghi khác; sai thì `6A86` |
| Số | 2 byte, byte cao trước, 0–32767 (Java Card 2.2.2 không bắt buộc có kiểu `int`) |
| Tiền | đơn vị nghìn đồng: 25.000 đ = `00 19`. Ví tối đa 5.000 (5 triệu đồng) |
| Ngày | số ngày từ 01/01/2000: 02/12/2026 = 9832 = `26 68` |
| PIN, PUK | chữ số ASCII: "123456" = `31 32 33 34 35 36`. PIN 6 số, PUK 8 số |
| Chữ ký | RSA-1024, SHA-1, PKCS#1 v1.5, luôn 128 byte |
| Độ dài | mọi lệnh vừa một APDU ngắn: gửi ≤ 255 byte, nhận ≤ 256 byte |

## 2. Bảng lệnh

Cột "Mảng": phần sẽ viết lệnh đó. **Mảng 1 đã chạy**; các lệnh khác thẻ trả `6D00` cho đến khi được viết.

| INS | Lệnh | Mảng | Điều kiện | Gửi | Nhận |
|---|---|---|---|---|---|
| `10` | GET_STATUS | **1** | luôn được | – | 17 byte, xem mục 3 |
| `11` | ISSUE_INIT | **1** | thẻ trắng | cardId 8 · PIN 6 · PUK 8 | – |
| `12` | SET_SCHOOL_KEY | **1** | thẻ trắng, đã INIT | modulus 128 · số mũ 1–4 | – |
| `13` | GET_PUBLIC_KEY | **1** | đã INIT | – | modulus 128 · số mũ |
| `14` | ISSUE_FINISH | **1** | thẻ trắng, đủ các bước | – | – |
| `F0` | TERMINATE | **1** | đã phát hành | chữ ký trường 128 | – |
| `20` | VERIFY_PIN | 2 | hoạt động | PIN 6 | – |
| `21` | CHANGE_PIN | 2 | hoạt động | PIN cũ 6 · PIN mới 6 | – |
| `22` | UNBLOCK_PIN | 2 | hoạt động hoặc khóa PIN | PUK 8 · PIN mới 6 | – |
| `23` | LOGOUT | 2 | hoạt động | – | – |
| `30` | WRITE_DATA P1=`01` | 3 | thẻ trắng | hồ sơ 112 | – |
| `30` | WRITE_DATA P1=`01` | 3 | hoạt động, đã nhập PIN | hồ sơ 112 · chữ ký trường 128 | – |
| `30` | WRITE_DATA P1=`02`, P2=khối 0–34 | 3 | thẻ trắng, hoặc đã nhập PIN | ảnh ≤ 240, chia hết cho 16 | – |
| `30` | WRITE_DATA P1=`03` | 3 | như trên | tổng độ dài ảnh 2 | – |
| `31` | READ_DATA P1=`01` | 3 | đã nhập PIN | – | hồ sơ 112 |
| `31` | READ_DATA P1=`02`, P2=khối | 3 | đã nhập PIN | – | ảnh ≤ 240 |
| `32` | SET_PHONE | 3 | đã nhập PIN | SĐT 10 | – |
| `50` | INTERNAL_AUTH | 4 | đã phát hành | số ngẫu nhiên 16 | chữ ký thẻ 128 |
| `40` | GET_BALANCE | 5 | đã nhập PIN | – | số dư 2 · đã chi hôm nay 2 · hạn mức 2 · ngày gần nhất 2 · counter 2 |
| `41` | TOPUP | 5 | đã nhập PIN | tiền 2 · ngày 2 · counter 2 · nonce 8 · chữ ký trường 128 | số dư 2 · counter 2 · chữ ký thẻ 128 |
| `42` | PAY | 5 | đã nhập PIN | tiền 2 · ngày 2 · nonce 8 | số dư 2 · counter 2 · chữ ký thẻ 128 |
| `43` | GET_HISTORY | 5 | đã nhập PIN | – | tối đa 10 bản ghi × 16 |
| `44` | SET_LIMIT | 5 | đã nhập PIN | hạn mức 2 (nâng thì thêm chữ ký trường 128) | – |

Sau PAY và TOPUP thẻ tự hủy phiên PIN, nên giao dịch nào cũng phải nhập lại PIN.

## 3. Phản hồi của GET_STATUS (17 byte)

| Byte | Nội dung | Ví dụ |
|---|---|---|
| 0 | phiên bản bảng lệnh | `10` = 1.0 |
| 1 | trạng thái: `00` trắng, `01` hoạt động, `02` khóa PIN, `03` vô hiệu | `01` |
| 2 | bước phát hành đã xong: bit 0 = INIT, bit 1 = khóa trường, bit 2 = hồ sơ (mảng 3) | `03` |
| 3 | số lượt PIN còn lại | `03` |
| 4 | số lượt PUK còn lại | `05` |
| 5–6 | counter giao dịch | `00 00` |
| 7–8 | độ dài ảnh | `00 00` |
| 9–16 | cardId | `00 00 00 00 00 00 03 E9` |

## 4. Mã trạng thái (SW)

| SW | Ý nghĩa |
|---|---|
| `9000` | thành công |
| `63Cx` | sai PIN/PUK, còn x lần |
| `6700` | sai độ dài |
| `6982` | chưa nhập PIN |
| `6983` | PIN/PUK đã bị khóa |
| `6985` | sai trạng thái thẻ hoặc sai thứ tự phát hành |
| `6A80` | dữ liệu sai (ví dụ PIN có chữ cái) |
| `6A82` | thẻ không có applet này |
| `6A86` | sai P1/P2 |
| `6D00` | lệnh chưa hỗ trợ |
| `6E00` | sai CLA |
| `9401` | số dư không đủ |
| `9402` | vượt số dư tối đa của ví |
| `9403` | vượt hạn mức ngày |
| `9404` | chữ ký của trường không hợp lệ |
| `9405` | counter không khớp (lệnh cũ bị phát lại) |

Năm mã `94xx` là mã riêng của đồ án. ISO 7816-4 dành dải `9xxx` (trừ `9000`) cho ứng dụng tự định nghĩa,
nên không đụng mã chuẩn nào.

## 5. Dãy byte đem ký

Byte đầu là nhãn, để chữ ký của lệnh này không dùng lại được cho lệnh khác.

| Ai ký | Dùng cho | Dãy byte |
|---|---|---|
| Trường | TERMINATE | `X` · cardId 8 · counter 2 |
| Trường | TOPUP | `N` · cardId 8 · tiền 2 · ngày 2 · counter 2 |
| Trường | nâng SET_LIMIT | `L` · cardId 8 · hạn mức 2 · counter 2 |
| Trường | sửa hồ sơ | `H` · cardId 8 · counter 2 · hồ sơ 112 |
| Thẻ | INTERNAL_AUTH | `A` · cardId 8 · số ngẫu nhiên 16 |
| Thẻ | biên nhận PAY / TOPUP | `P` hoặc `T` · cardId 8 · tiền 2 · số dư mới 2 · counter mới 2 · ngày 2 · nonce 8 |

Thẻ chỉ trả số dư, counter và chữ ký; phần mềm tự ghép lại dãy byte (nó đã biết các trường còn lại) rồi kiểm.

## 6. Bố cục dữ liệu trên thẻ

**Hồ sơ, 112 byte (7 khối AES):** mã SV 10 · họ tên 48 · năm sinh 2 · tháng 1 · ngày 1 · lớp 12 · khoa 16 ·
SĐT 10 · loại thẻ 1 (`01` SV, `02` CB) · hạn thẻ 2 · dự phòng 9. Chữ dùng UTF-8, thiếu thì đệm `00`.

**Khối ví, 16 byte:** số dư 2 · đã chi hôm nay 2 · ngày gần nhất 2 · hạn mức ngày 2 · dự phòng 8.

**Bản ghi lịch sử, 16 byte:** loại 1 · tiền 2 · số dư 2 · counter 2 · ngày 2 · dự phòng 7.

**Ảnh:** JPEG ≤ 8192 byte, chia khối 240 byte; khối cuối đệm `00` cho chia hết 16. Ghi khối 0 thì ảnh cũ
mất hiệu lực, ghi xong hết mới gửi P1=`03` để chốt độ dài: đứt giữa chừng không bao giờ hiện ảnh hỏng.

## 7. Trình tự chuẩn

**Phát hành:** SELECT → GET_STATUS (phải là trắng) → ISSUE_INIT → SET_SCHOOL_KEY → GET_PUBLIC_KEY →
*(mảng 3: ghi hồ sơ, ảnh)* → ISSUE_FINISH. Đứt giữa chừng thì gửi lại từ ISSUE_INIT.

**Thanh toán:** SELECT → GET_STATUS → INTERNAL_AUTH → VERIFY_PIN → đọc hồ sơ và ảnh → *thu ngân xác nhận* → PAY.

## 8. Khác với bản đặc tả ban đầu

| Thay đổi | Lý do |
|---|---|
| GET_STATUS thêm phiên bản, bước phát hành, lượt PUK | phần mềm phát hiện thẻ khác phiên bản, biết thẻ phát hành dở ở đâu |
| Khóa PIN và vô hiệu do hết PUK được suy ra từ bộ đếm, không lưu cờ riêng | rút thẻ đúng lúc nhập sai cũng không làm hai nơi lệch nhau |
| Sửa hồ sơ khi thẻ hoạt động cần chữ ký trường; thêm SET_PHONE chỉ cần PIN | nếu chỉ cần PIN, chủ thẻ tự gia hạn thẻ hoặc đổi loại thẻ được |
| Biên nhận trả 132 byte thay vì gửi lại mọi trường | ngắn hơn, và phần mềm buộc phải kiểm đúng số tiền nó đã gửi |
| Thêm nhãn 1 byte trước mọi dãy byte đem ký | chữ ký lệnh này không dùng lại cho lệnh khác |
| Lỗi nghiệp vụ dùng `94xx` | bản cũ dùng chung `6982` cho "chưa nhập PIN" và "chữ ký sai", không phân biệt được |
| Thêm LOGOUT, bước chốt ảnh | học từ MarketCard |
| Ảnh hiện **sau** khi nhập PIN | đọc ảnh cần PIN; đặc tả cũ viết ngược |
| Khối ví thêm hạn mức ngày | thẻ phải tự chặn vượt hạn mức |
| Bảng `transactions` cần cột `status`; `card_counter` để NULL cho đến khi CONFIRMED | dòng nạp tiền thất bại không chặn giao dịch kế tiếp |
