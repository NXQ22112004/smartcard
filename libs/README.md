# Thư viện đi kèm

| File | Nguồn | Giấy phép |
|---|---|---|
| `jcardsim-3.0.5-canteen.jar` | tự build từ [licel/jcardsim](https://github.com/licel/jcardsim), commit `caa8af2`, cộng bản vá `jcardsim.patch`; bỏ phần ví dụ và phần lưu thẻ ra đĩa | Apache 2.0 |
| `bcprov-1.77.jar` | Bouncy Castle 1.77 (gói Ubuntu `libbcprov-java`) | MIT |
| `h2-2.2.220.jar` | [H2](https://h2database.com) 2.2.220 (gói Ubuntu `libh2-java`), CSDL chạy ngay trong phần mềm | MPL 2.0 hoặc EPL 1.0 |
| `mariadb-java-client-2.7.6.jar` | [MariaDB Connector/J](https://github.com/mariadb-corporation/mariadb-connector-j) 2.7.6 (gói Ubuntu `libmariadb-java`), nối được cả MySQL 8 | LGPL 2.1 |
| `jbcrypt-0.4.jar` | [jBCrypt](https://www.mindrot.org/projects/jBCrypt/) 0.4 (gói Ubuntu `libjbcrypt-java`), băm mật khẩu nhân viên | ISC |
| `junit-4.13.2.jar` | JUnit 4 (đi kèm Gradle 8.14.3), chỉ để kiểm thử | EPL 1.0 |
| `hamcrest-core-1.3.jar` | Hamcrest (đi kèm Gradle 8.14.3), chỉ để kiểm thử | BSD |

jCardSim chứa các lớp Java Card API của Oracle đã được thay phần ruột để chạy trên máy tính, giống bản
phát hành chính thức của jCardSim. Dùng cho mục đích học tập.

**Bản vá**, hai chỗ:

- jCardSim gốc khởi tạo bộ sinh số ngẫu nhiên của `KeyPair` bằng hạt giống cố định, nên mọi thẻ ảo sinh ra cùng
  một khóa RSA. Bản vá lấy hạt giống từ hệ điều hành.
- Khóa RSA dạng CRT ký là lỗi `6F00` khi chạy cùng Bouncy Castle 1.77, vì khóa CRT không giữ số mũ công khai mà
  bản này lại cần. Bản vá tính lại số mũ đó từ khóa.

SHA-256:

```
5e0be358a7038ddae4fdad253b20aa7beb6cc261d70069b703b7f3e16d109ea6  bcprov-1.77.jar
d4a55636d4aecb355922cf7ca1e30f4b36862a30a2f08e6e9879e28d9ba73007  h2-2.2.220.jar
66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9  hamcrest-core-1.3.jar
9cb96e9c1decae425f4b7f7332d6594c1ac5be3b572db1ba8c1f16340e2f9149  jbcrypt-0.4.jar
2f1b256b32491ea1a47f4a9364e4aea6ea923323f7f008f880919543fe3d007b  jcardsim-3.0.5-canteen.jar
8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3  junit-4.13.2.jar
ae61a5752d865b2c2ce611f4fb06540248c5a855496a450c038fd480b9d2230e  mariadb-java-client-2.7.6.jar
```
