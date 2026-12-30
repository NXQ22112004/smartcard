# Thư viện đi kèm

| File | Nguồn | Giấy phép |
|---|---|---|
| `jcardsim-3.0.5-canteen.jar` | tự build từ [licel/jcardsim](https://github.com/licel/jcardsim), commit `caa8af2`, cộng bản vá `jcardsim.patch`; bỏ phần ví dụ và phần lưu thẻ ra đĩa | Apache 2.0 |
| `bcprov-1.77.jar` | Bouncy Castle 1.77 (gói Ubuntu `libbcprov-java`) | MIT |
| `junit-4.13.2.jar` | JUnit 4 (đi kèm Gradle 8.14.3), chỉ để kiểm thử | EPL 1.0 |
| `hamcrest-core-1.3.jar` | Hamcrest (đi kèm Gradle 8.14.3), chỉ để kiểm thử | BSD |

jCardSim chứa các lớp Java Card API của Oracle đã được thay phần ruột để chạy trên máy tính, giống bản
phát hành chính thức của jCardSim. Dùng cho mục đích học tập.

**Bản vá:** jCardSim gốc khởi tạo bộ sinh số ngẫu nhiên của `KeyPair` bằng hạt giống cố định, nên mọi thẻ ảo
sinh ra cùng một khóa RSA. Bản vá lấy hạt giống từ hệ điều hành.

SHA-256:

```
5e0be358a7038ddae4fdad253b20aa7beb6cc261d70069b703b7f3e16d109ea6  bcprov-1.77.jar
66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9  hamcrest-core-1.3.jar
8e745ab6aa6d5a04ea46ecd45ea8ec99f2af85640175b7ec07b019bdfc0de2fd  jcardsim-3.0.5-canteen.jar
8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3  junit-4.13.2.jar
```
