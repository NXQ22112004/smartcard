# Bảng APDU – Thẻ căn tin trường

Phiên bản **1.3** (byte `13`). Đây là hợp đồng giữa applet và phần mềm. Muốn sửa phải báo cả nhóm, sửa cùng lúc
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

Mọi lệnh trong bảng đều đã chạy. Cột "Có từ" cho biết lệnh làm ở đợt nào.

| INS | Lệnh | Có từ | Điều kiện | Gửi | Nhận |
|---|---|---|---|---|---|
| `10` | GET_STATUS | Nền | luôn được | – | 17 byte, xem mục 3 |
| `11` | ISSUE_INIT | Nền | thẻ trắng | cardId 8 · PIN 6 · PUK 8 | – |
| `12` | SET_SCHOOL_KEY | Nền | thẻ trắng, đã INIT | modulus 128 · số mũ 1–4 | – |
| `13` | GET_PUBLIC_KEY | Nền | đã INIT | – | modulus 128 · số mũ |
| `14` | ISSUE_FINISH | Nền | thẻ trắng, đủ các bước | – | – |
| `F0` | TERMINATE | Nền | đã phát hành | chữ ký trường 128 | – |
| `20` | VERIFY_PIN | Đợt 1 | hoạt động | PIN 6 | – |
| `21` | CHANGE_PIN | Đợt 1 | hoạt động | PIN cũ 6 · PIN mới 6 | – |
| `22` | UNBLOCK_PIN | Đợt 1 | hoạt động hoặc khóa PIN | PUK 8 · PIN mới 6 | – |
| `23` | LOGOUT | Đợt 1 | hoạt động | – | – |
| `30` | WRITE_DATA P1=`01` | Đợt 1 | thẻ trắng, vừa INIT | hồ sơ 112 | – |
| `30` | WRITE_DATA P1=`02`, P2=khối 0–34 | Đợt 1 | thẻ trắng, vừa INIT, ghi lần lượt từ khối 0 | ảnh ≤ 240, chia hết cho 16 | – |
| `30` | WRITE_DATA P1=`03` | Đợt 1 | thẻ trắng, đã ghi đủ khối | tổng độ dài ảnh 2 | – |
| `31` | READ_DATA P1=`01` | Đợt 1 | đã nhập PIN | – | hồ sơ 112 |
| `31` | READ_DATA P1=`02`, P2=khối | Đợt 1 | đã nhập PIN | – | ảnh ≤ 240 |
| `30` | WRITE_DATA P1=`01` | Đợt 2 | hoạt động, đã nhập PIN | hồ sơ 112 · chữ ký trường 128 | –, counter tăng 1 |
| `32` | SET_PHONE | Đợt 2 | đã nhập PIN | SĐT 10 chữ số | – |
| `F1` | READ_RAW P1=`01` | Đợt 2 | hoạt động, **không cần PIN** | – | IV 16 · hồ sơ mã hóa 112 |
| `F1` | READ_RAW P1=`02`, P2=khối | Đợt 2 | như trên | – | khối ảnh mã hóa ≤ 240 |
| `F1` | READ_RAW P1=`03` | **Đợt 3** | như trên | – | IV 16 · ví mã hóa 16 · lịch sử mã hóa 160 |
| `50` | INTERNAL_AUTH | Đợt 2 | hoạt động hoặc khóa PIN | số ngẫu nhiên 16 | chữ ký thẻ 128 |
| `40` | GET_BALANCE | **Đợt 3** | đã nhập PIN | – | số dư 2 · đã chi hôm nay 2 · hạn mức 2 · ngày gần nhất 2 · counter 2 |
| `41` | TOPUP | **Đợt 3** | đã nhập PIN | tiền 2 · ngày 2 · counter 2 · nonce 8 · chữ ký trường 128 | số dư 2 · counter 2 · chữ ký thẻ 128 |
| `42` | PAY | **Đợt 3** | đã nhập PIN | tiền 2 · ngày 2 · nonce 8 | số dư 2 · counter 2 · chữ ký thẻ 128 |
| `43` | GET_HISTORY | **Đợt 3** | đã nhập PIN | – | tối đa 10 bản ghi × 16, mới nhất đứng trước |
| `44` | SET_LIMIT | **Đợt 3** | đã nhập PIN | hạn mức 2 (nâng thì thêm chữ ký trường 128) | –, có chữ ký thì counter tăng 1 |

**READ_RAW chỉ để demo** rằng đọc trộm EEPROM chỉ thấy dữ liệu đã mã hóa. Lệnh không bao giờ trả salt và khóa đã
bọc, vì có hai thứ đó là dò được PIN. Nạp lên thẻ thật thì đổi `DEMO` trong applet thành `false`.

**Phiên PIN:** VERIFY_PIN đúng thì mở phiên và mở khóa dữ liệu (DEK) vào RAM. Phiên đóng khi rút thẻ, LOGOUT, nhập sai PIN, đổi PIN hoặc mở khóa
bằng PUK. Sau PAY và TOPUP thành công thẻ cũng tự đóng phiên, nên giao dịch nào cũng phải nhập lại PIN.

**Thẻ tự quyết định khi trừ tiền,** không tin phần mềm: tiền phải từ 1 đến 5.000, không quá số dư (`9401`), không quá
hạn mức còn lại trong ngày (`9403`). Ngày gửi xuống mới hơn ngày gần nhất thì số đã chi tính lại từ 0; ngày cũ hơn thì
coi như vẫn trong ngày gần nhất, nên vặn lùi đồng hồ không được thêm hạn mức.

**TOPUP kiểm theo thứ tự:** PIN → chữ ký của trường (`9404`) → counter (`9405`) → số dư tối đa (`9402`). Nhờ thứ tự này,
`9404` nghĩa là lệnh bịa, `9405` nghĩa là lệnh thật nhưng cũ.

**SET_LIMIT có chữ ký** còn đặt số đã chi và ngày gần nhất về 0. Nhờ vậy cứu được thẻ bị một máy sai đồng hồ ghi ngày ở
tương lai.

**Lần sai cuối cùng** trả `63C0`; từ lần gọi sau trở đi mới trả `6983`. Sai PUK 5 lần thì thẻ vô hiệu, mọi lệnh
PIN/PUK trả `6985`.

## 3. Phản hồi của GET_STATUS (17 byte)

| Byte | Nội dung | Ví dụ |
|---|---|---|
| 0 | phiên bản bảng lệnh | `13` = 1.3 |
| 1 | trạng thái: `00` trắng, `01` hoạt động, `02` khóa PIN, `03` vô hiệu | `01` |
| 2 | bước phát hành đã xong: bit 0 = INIT, bit 1 = khóa trường, bit 2 = hồ sơ | `07` |
| 3 | số lượt PIN còn lại | `03` |
| 4 | số lượt PUK còn lại | `05` |
| 5–6 | counter: tăng 1 sau mỗi lần nạp tiền, thanh toán, sửa hồ sơ hoặc đặt hạn mức có chữ ký trường | `00 00` |
| 7–8 | độ dài ảnh | `00 00` |
| 9–16 | cardId | `00 00 00 00 00 00 03 E9` |

## 4. Mã trạng thái (SW)

| SW | Ý nghĩa |
|---|---|
| `9000` | thành công |
| `63Cx` | sai PIN/PUK, còn x lần |
| `6700` | sai độ dài |
| `6982` | chưa nhập PIN |
| `6983` | PIN đang bị khóa |
| `6985` | sai trạng thái thẻ, sai thứ tự phát hành, hoặc khối ảnh gửi không liền mạch |
| `6A80` | dữ liệu sai (PIN có chữ cái, chốt ảnh sai độ dài) |
| `6A82` | thẻ không có applet này |
| `6A86` | sai P1/P2, hoặc không có khối ảnh đó |
| `6D00` | lệnh chưa hỗ trợ |
| `6E00` | sai CLA |
| `9401` | số dư không đủ |
| `9402` | vượt số dư tối đa của ví |
| `9403` | vượt hạn mức ngày |
| `9404` | thiếu chữ ký của trường, hoặc chữ ký không hợp lệ |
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
SĐT 10 · loại thẻ 1 (`01` SV, `02` CB) · hạn thẻ 2 · dự phòng 9. Chữ dùng UTF-8 dạng NFC, thiếu thì đệm `00`.

**Khóa mã hóa.** Hồ sơ và ảnh mã hóa bằng DEK, khóa AES-128 ngẫu nhiên sinh trên thẻ lúc ISSUE_INIT.

| Nằm ở | Nội dung | Dài |
|---|---|---|
| EEPROM | `pinSalt`, `pukSalt`: số ngẫu nhiên, đổi mới mỗi lần bọc lại | 16 + 16 |
| EEPROM | `pinWrap` = AES-ECB(KEK_PIN, DEK), `pukWrap` = AES-ECB(KEK_PUK, DEK) | 16 + 16 |
| RAM | DEK bản rõ, chỉ có khi phiên PIN đang mở hoặc đang phát hành | 16 |

KEK = 16 byte đầu của SHA-256(salt ‖ PIN hoặc PUK). Bọc đúng một khối 16 byte nên applet dùng
luôn bộ mã AES-CBC với IV = 0, kết quả y hệt ECB. Đổi PIN hay mở khóa chỉ bọc lại DEK, không mã hóa lại dữ liệu.

**Hồ sơ trong EEPROM, 128 byte:** IV 16 · AES-CBC(DEK, hồ sơ 112). Mỗi lần ghi dùng IV mới.

**Ví trong EEPROM, 32 byte:** IV 16 · AES-CBC(DEK, khối ví 16). Khối ví: số dư 2 · đã chi hôm nay 2 · hạn mức ngày 2 ·
ngày gần nhất 2 · `00` × 8. Lúc phát hành: số dư 0, hạn mức 100 (100.000 đ).

**Lịch sử trong EEPROM, 160 byte:** vòng 10 ô, mỗi ô một bản ghi 16 byte mã hóa AES với IV = 0. Bản ghi: loại 1 (`T` nạp,
`P` trả) · tiền 2 · số dư 2 · counter 2 · ngày 2 · `00` × 7. Counter không bao giờ lặp nên không có hai bản ghi giống
nhau, dùng IV = 0 vẫn không lộ gì.

Ví, bản ghi lịch sử và counter ghi trong **một giao dịch**: rút thẻ giữa chừng thì hoặc cả ba cùng đổi, hoặc không gì đổi.
Thẻ ký biên nhận **trước** khi ghi, vì ký là việc lâu nhất.

**Ảnh:** JPEG ≤ 8192 byte, chia khối 240 byte; khối cuối đệm `00` cho chia hết 16. Ghi khối 0 thì ảnh cũ
mất hiệu lực, ghi xong hết mới gửi P1=`03` để chốt độ dài: đứt giữa chừng không bao giờ hiện ảnh hỏng.
Mỗi khối mã hóa AES-CBC riêng, IV = `photoIv` với byte cuối XOR số khối; `photoIv` sinh mới khi ghi khối 0.

## 7. Trình tự chuẩn

**Phát hành:** SELECT → GET_STATUS (phải là trắng) → ISSUE_INIT → SET_SCHOOL_KEY → GET_PUBLIC_KEY →
WRITE_DATA hồ sơ → *(ảnh từng khối → chốt ảnh)* → ISSUE_FINISH. Đứt giữa chừng thì gửi lại từ ISSUE_INIT,
vì DEK nằm trong RAM đã mất. Hồ sơ bắt buộc, ảnh thì không.

**Mỗi lần cắm thẻ:** SELECT → GET_STATUS → INTERNAL_AUTH → kiểm chữ ký bằng khóa công khai của thẻ lấy từ CSDL.
Không khớp là thẻ giả, phần mềm không gửi thêm lệnh nào.

**Sửa hồ sơ:** VERIFY_PIN → READ_DATA → GET_STATUS (lấy counter) → trường ký → WRITE_DATA hồ sơ mới + chữ ký.

**Xem hồ sơ:** SELECT → GET_STATUS (biết độ dài ảnh) → VERIFY_PIN → READ_DATA hồ sơ → READ_DATA từng khối ảnh.

**Thanh toán:** SELECT → GET_STATUS → INTERNAL_AUTH → VERIFY_PIN → đối soát → đọc hồ sơ và ảnh → *thu ngân xác nhận* → PAY.

**Nạp tiền:** như trên đến hết đối soát → trường ký lệnh nạp với counter hiện tại → TOPUP.

**Đối soát:** GET_BALANCE → GET_HISTORY → so counter, số dư, từng bản ghi với sổ giao dịch trong CSDL.

## 8. Khác với bản đặc tả ban đầu

| Thay đổi | Lý do |
|---|---|
| GET_STATUS thêm phiên bản, bước phát hành, lượt PUK | phần mềm phát hiện thẻ khác phiên bản, biết thẻ phát hành dở ở đâu |
| Khóa PIN và vô hiệu do hết PUK được suy ra từ bộ đếm, không lưu cờ riêng | rút thẻ đúng lúc nhập sai cũng không làm hai nơi lệch nhau |
| Sửa hồ sơ khi thẻ hoạt động cần chữ ký trường; thêm SET_PHONE chỉ cần PIN | nếu chỉ cần PIN, chủ thẻ tự gia hạn thẻ hoặc đổi loại thẻ được |
| Biên nhận trả 132 byte thay vì gửi lại mọi trường | ngắn hơn, và phần mềm buộc phải kiểm đúng số tiền nó đã gửi |
| Thêm nhãn 1 byte trước mọi dãy byte đem ký | chữ ký lệnh này không dùng lại cho lệnh khác |
| Lỗi nghiệp vụ dùng `94xx` | bản cũ dùng chung `6982` cho "chưa nhập PIN" và "chữ ký sai", không phân biệt được |
| Thêm LOGOUT, bước chốt ảnh | học từ MarketCard, xem mục 10 |
| Ảnh chỉ ghi lúc phát hành, muốn đổi thì cấp thẻ mới | nếu chỉ cần PIN, chủ thẻ tự thay ảnh rồi cho người khác mượn thẻ được |
| Sửa hồ sơ cũng tăng counter | nếu không, chủ thẻ ghi lại lệnh sửa cũ rồi gửi lại để quay về hồ sơ trước |
| READ_RAW không trả salt và khóa đã bọc | có hai thứ đó thì thử hết 1.000.000 PIN trên máy tính chỉ mất vài giây |
| Ảnh hiện **sau** khi nhập PIN | đọc ảnh cần PIN; đặc tả cũ viết ngược |
| Khối ví thêm hạn mức ngày | thẻ phải tự chặn vượt hạn mức |
| Thẻ ký biên nhận trước khi ghi, không phải sau | khoảng "đã trừ tiền mà chưa kịp trả lời" chỉ còn vài mili giây |
| Đặt hạn mức có chữ ký cũng tăng counter | nếu không, chủ thẻ ghi lại lệnh nâng cũ, hạ xuống rồi gửi lại để nâng lên |
| Bảng `transactions` cần cột `status`; `card_counter` để NULL cho đến khi CONFIRMED | dòng nạp tiền thất bại không chặn giao dịch kế tiếp |

## 9. Lịch sử phiên bản

| Phiên bản | Thay đổi |
|---|---|
| 1.0 (`10`) | phần nền: vòng đời thẻ, phát hành, vô hiệu |
| 1.1 (`11`) | đợt 1: PIN, PUK, ghi/đọc hồ sơ và ảnh; phát hành bắt buộc có hồ sơ |
| 1.2 (`12`) | đợt 2: mã hóa AES, INTERNAL_AUTH, sửa hồ sơ có chữ ký trường, SET_PHONE, READ_RAW |
| 1.3 (`13`) | đợt 3: ví tiền, nạp, thanh toán, lịch sử, hạn mức; READ_RAW thêm P1=`03` |

## 10. Phần học từ dự án MarketCard

Nhóm đã đọc [MarketCard](https://github.com/tmcoi1604/marketcard) trước khi viết. Các phần làm theo cách của họ:

| Phần | Giống ở điểm nào |
|---|---|
| Khung `process()` và cách chia khối trong file applet | cùng bố cục |
| Vòng lặp nhận dữ liệu `receive()` | cùng cấu trúc với `receiveAll()` của họ |
| Nạp khóa công khai của trường | cùng định dạng: modulus 128 · số mũ 1–4, chỉ nhận khi thẻ còn trắng |
| LOGOUT, bước chốt độ dài ảnh | cùng ý tưởng |
| Khóa dữ liệu ngẫu nhiên (DEK) bọc bằng khóa sinh từ PIN | cùng ý tưởng; đặc tả của nhóm có từ trước |
| Biên nhận do thẻ ký, nhãn `P` và `T`, có counter và nonce | cùng cách ghép dãy byte |

Phần khác: phát hành nhiều bước có cờ, 4 trạng thái thẻ, vô hiệu có chữ ký trường, mở khóa bằng PUK thay vì chữ ký
quản trị, `OwnerPIN` thay vì tự băm PIN, SHA-256 thay vì SHA-1 khi sinh khóa. Ở phần ví: nạp tiền phải có chữ ký của
trường (MarketCard chỉ cần PIN), số dư được mã hóa, có lịch sử trên thẻ và hạn mức ngày, ký biên nhận trước khi ghi.
