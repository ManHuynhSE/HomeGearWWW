# HomeGear

Ứng dụng thương mại điện tử thiết bị gia đình: Spring Boot + Thymeleaf + Spring Data JPA + MariaDB, có chatbot AI (Google Gemini), thanh toán VNPay và upload ảnh sản phẩm lên Amazon S3. Chạy local trực tiếp, không cần Docker.
Link: https://homegear.manhuynh.ggff.net/

## Chạy nhanh trong 5 phút

Làm theo đúng 5 bước dưới đây trên máy mới là chạy được. Chỉ bước 2 và 3 cần sửa theo máy của bạn, còn lại copy y nguyên.

### Bước 1 — Clone source

```bash
git clone https://github.com/ManHuynhSE/HomeGearWWW.git
cd HomeGearWWW
```

### Bước 2 — Tạo database

Cần MariaDB 11 trở lên đang chạy trên máy. Kết nối MariaDB bằng HeidiSQL, DBeaver hoặc client dòng lệnh rồi chạy:

```sql
CREATE DATABASE demoprj
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

Không cần tạo bảng tay: ứng dụng tự tạo/cập nhật các bảng ở lần chạy đầu tiên (`spring.jpa.hibernate.ddl-auto=update`).

### Bước 3 — Tạo file `.env`

```powershell
# Windows (PowerShell)
Copy-Item .env.example .env
```

```bash
# macOS / Linux
cp .env.example .env
```

Mở `.env` và sửa 3 dòng này theo MariaDB trên máy bạn. File mẫu đã điền sẵn cho MariaDB local (`root` / `sapassword`); nếu mật khẩu root máy bạn khác thì sửa lại:

```properties
DB_URL=jdbc:mariadb://localhost:3306/demoprj
DB_USERNAME=root
DB_PASSWORD=sapassword
```

Các key còn lại có thể để trống ở lần chạy đầu — xem bảng ở mục [Cấu hình](#cấu-hình) để biết key nào bắt buộc cho từng tính năng. **Không commit `.env`** (file này đã nằm trong `.gitignore`, chỉ `.env.example` được đưa lên Git).

### Bước 4 — Chạy ứng dụng

```powershell
# Windows (PowerShell)
.\mvnw.cmd spring-boot:run
```

```bash
# macOS / Linux
./mvnw spring-boot:run
```

Không cần cài Maven riêng, dự án có sẵn Maven Wrapper (`mvnw.cmd` / `mvnw`). Lần chạy đầu tiên sẽ tải Maven và các dependency (khoảng 200 MB) nên cần mạng và chờ vài phút.

### Bước 5 — Mở shop

Mở trình duyệt vào <http://localhost:8080>. Lần đầu database trống, ứng dụng tự tạo 2 danh mục và 2 sản phẩm mẫu.

Muốn có đủ catalog thì nạp thêm dữ liệu mẫu (xem mục [Dữ liệu mẫu](#dữ-liệu-mẫu)).

## Yêu cầu

| Thứ | Phiên bản | Ghi chú |
| --- | --- | --- |
| Git | bất kỳ | để clone source |
| JDK | 17 | kiểm tra bằng `java -version`, phải hiện `17.x` |
| MariaDB | 11 trở lên | đã kiểm chứng trên 11.8 và 12.2; test dùng MariaDB thật, không dùng H2 |
| RAM trống | khoảng 1 GB | ứng dụng chạy với heap ~512 MB |
| Mạng | — | lần đầu tải dependency; AI, VNPay, S3 cần mạng |

Không cần cài Maven, không cần Docker.

## Cấu hình

Tất cả cấu hình qua file `.env` (xem mẫu đầy đủ trong `.env.example`). Bảng dưới đây cho biết key nào cần cho tính năng nào:

| Key | Bắt buộc để | Ghi chú |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | chạy shop | mặc định `jdbc:mariadb://localhost:3306/demoprj`, `root`, `sapassword` |
| `ADMIN_SEED_EMAIL`, `ADMIN_SEED_PASSWORD` | tạo tài khoản admin lần đầu | xem mục [Tài khoản admin](#tài-khoản-admin) |
| `TRACKING_SALT` | tracking hành vi | chuỗi ngẫu nhiên dài ít nhất 32 ký tự; nếu để trống, tracking bỏ qua sự kiện thay vì lưu session ID chưa băm |
| `AI_API_KEY` | chatbot AI, tìm kiếm ngữ nghĩa | key Google AI (Gemini); chỉ cần khi chạy profile `dev`/`prod` |
| `S3_BUCKET`, `AWS_REGION` | upload ảnh sản phẩm | xem mục [Ảnh sản phẩm](#ảnh-sản-phẩm--s3) |
| `MAIL_USERNAME`, `MAIL_APP_PASSWORD` | gửi email xác nhận đơn, quên mật khẩu | Gmail SMTP + app password; để trống thì ứng dụng bỏ qua việc gửi mail thay vì lỗi |
| `STORE_BASE_URL` | link trong email | mặc định `http://localhost:8080` |
| `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`, `PAYMENT_BASE_URL` | thanh toán VNPay | xem mục [Thanh toán](#thanh-toán) |
| `CLOUDFLARE_API_TOKEN`, `NGROK_AUTHTOKEN` | public URL để test local | chỉ cần khi muốn đưa localhost ra internet |
| `GCLOUD_RW_API_KEY` | đẩy metrics lên Grafana Cloud | chỉ cần khi chạy Alloy, không ảnh hưởng shop |

## Dữ liệu mẫu

Ứng dụng tự seed 2 danh mục + 2 sản phẩm khi bảng trống. Muốn có đủ catalog (31 sản phẩm, 7 danh mục, kèm ảnh và thông số kỹ thuật), chạy file SQL sau **lần chạy đầu tiên** (khi các bảng đã được tạo):

```bash
mysql -u root -p demoprj -e "source src/main/resources/db/seed-homegear.sql"
```

Hoặc mở file `src/main/resources/db/seed-homegear.sql` trong HeidiSQL/DBeaver rồi chạy. File này chạy lại được an toàn (danh mục upsert, sản phẩm chỉ thêm khi chưa có tên đó). Ảnh trong file mẫu host trên Wikimedia Commons nên không cần S3 vẫn xem được.

Nếu chạy profile `dev` và đã có dữ liệu vector trước khi nạp catalog, gọi endpoint dành cho admin `POST /admin/ai/reindex` sau khi seed để cập nhật chỉ mục. Nếu chưa có dữ liệu vector, ứng dụng tự chạy ETL khi khởi động.

## Tài khoản admin

Có 2 cách, chọn 1:

**Cách 1 — Seed từ `.env` (cho lần thiết lập đầu tiên).** Thêm vào `.env` trước khi chạy lần đầu:

```properties
ADMIN_SEED_EMAIL=admin@example.com
ADMIN_SEED_PASSWORD=mat-khau-manh-it-nhat-12-ky-tu
```

Ứng dụng chỉ tạo tài khoản admin khi cả 2 giá trị đều có và mật khẩu dài ít nhất 12 ký tự; để trống thì không tạo tài khoản nào. Sau khi đăng nhập lần đầu thì đổi mật khẩu rồi xóa 2 dòng này khỏi `.env`.

**Cách 2 — Đăng ký rồi nâng quyền.** Đăng ký 1 tài khoản thường trên shop (`/register`), rồi chạy SQL sau trên database `demoprj`:

```sql
UPDATE user_accounts SET role = 'ADMIN' WHERE email = 'email-ban-vua-dang-ky@example.com';
```

Sau đó đăng xuất rồi đăng nhập lại là vào được trang quản trị `/admin`.

## Thanh toán

- **COD (mặc định):** chạy ngay, không cần cấu hình gì thêm.
- **VNPay:** đăng ký sandbox tại [sandbox.vnpayment.vn](https://sandbox.vnpayment.vn), điền vào `.env`:
  ```properties
  VNPAY_TMN_CODE=<ma-dinh-danh-terminal>
  VNPAY_HASH_SECRET=<khoa-bi-mat>
  PAYMENT_BASE_URL=http://localhost:8080
  ```
  Thanh toán có hiệu lực 30 phút: quá hạn mà chưa thanh toán thì đơn tự hủy và hoàn lại tồn kho.
- **Lưu ý khi test VNPay ở local:** VNPay gửi kết quả thanh toán (IPN) về server qua URL công khai. `localhost` không nhận được IPN, nên muốn test thanh toán thật thì phải đưa shop ra internet (ngrok hoặc Cloudflare Tunnel) rồi đăng ký URL IPN `https://<domain-cua-ban>/payment/ipn/vnpay` trong trang quản trị merchant của VNPay. Không cấu hình IPN theo từng giao dịch — VNPay chỉ chấp nhận URL đã đăng ký trong portal, cấu hình sai sẽ báo lỗi chữ ký.

Chuyển khoản ngân hàng và MoMo hiện chưa bật (`bank-transfer-enabled=false`, `momo-enabled=false`).

## AI và vector store

Mặc định (không chọn profile) AI **tắt**: chatbot báo "dịch vụ AI chưa được bật". Muốn bật AI thì chạy với profile `dev` và cấu hình `AI_API_KEY`:

```powershell
# Windows (PowerShell)
.\mvnw.cmd "-Dspring-boot.run.profiles=dev" spring-boot:run
```

```bash
# macOS / Linux
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Profile `dev` bật Google Gemini (chat `gemini-3.5-flash-lite`, embedding `gemini-embedding-001`, 768 chiều) và MariaDB Vector Store (bảng `vector_store`). Khi ứng dụng khởi động, nếu bảng `vector_store` chưa có dòng nào, ETL sản phẩm và chính sách sẽ tự chạy nền — chờ log `AI vector reindex completed` trước khi kiểm tra tìm kiếm. Nạp lại chỉ mục bất cứ lúc nào bằng endpoint chỉ dành cho admin `POST /admin/ai/reindex`.

Giới hạn của chat: mỗi tin nhắn tối đa 500 ký tự, 10 yêu cầu/phút, timeout 30 giây; chat cửa hàng truy xuất tối đa 4 đoạn chính sách mỗi lượt, ngưỡng tương đồng 0.65.

## Ảnh sản phẩm — S3

Điền `S3_BUCKET` và `AWS_REGION` trong `.env`. Ứng dụng dùng AWS SDK default credential provider chain: credentials lấy từ biến môi trường, AWS CLI profile (`~/.aws/credentials`) hoặc IAM role của máy chạy ứng dụng. Không đặt access key/secret key trong source, README hay Git.

Bucket chứa ảnh sản phẩm cần public-read cho object ảnh: chỉ bật public access ở bucket cần thiết, chỉ cho `s3:GetObject` trên `products/*`; IAM role/user của ứng dụng chỉ cần `s3:PutObject` và `s3:DeleteObject` trên cùng prefix. Việc ghi/xóa luôn do backend thực hiện; trình duyệt không nhận AWS credentials.

Nếu chưa cấu hình S3, shop vẫn chạy bình thường, chỉ tính năng upload ảnh sản phẩm trong trang quản trị là chưa dùng được. Ảnh trong dữ liệu mẫu host ngoài nên vẫn hiển thị được. Trong trang quản trị, mỗi lần upload tối đa 5 ảnh JPEG/PNG/WebP, mỗi ảnh không quá 5 MB; ảnh được lưu dưới key `products/<id>/<UUID>.<ext>` và không bao giờ bị ghi đè.

## API docs — Swagger / OpenAPI

Tài liệu API tự sinh bằng springdoc-openapi (không cần annotation):

- Mở Swagger UI: http://localhost:8080/swagger-ui.html
- File đặc tả OpenAPI (JSON): http://localhost:8080/v3/api-docs

Ghi chú:

- Các endpoint `/api/chat`, `/api/track` mở công khai; `/api/admin/**` phải đăng nhập tài khoản ADMIN trên cùng trình duyệt trước.
- Gọi thử các endpoint POST trong Swagger UI cần kèm header `X-CSRF-TOKEN` (lấy từ meta `csrf-token` trên trang web), vì CSRF đang bật mặc định.
- Trên production, nếu không muốn lộ tài liệu API thì tắt bằng `springdoc.api-docs.enabled=false` và `springdoc.swagger-ui.enabled=false`.

## Kiểm thử

```powershell
# Windows (PowerShell)
.\mvnw.cmd test
```

```bash
# macOS / Linux
./mvnw test
```

Các bài kiểm thử tích hợp cần kết nối MariaDB thật theo cấu hình trong `.env` (mặc định `demoprj` trên localhost). Toàn bộ suite khoảng 177 test, chạy trực tiếp trên database thật với rollback nên ID đơn hàng có thể nhảy số sau mỗi lần chạy — đó là bình thường.

Bài kiểm thử semantic search/RAG gọi provider thật và tiêu thụ quota; chỉ chạy khi đã cấu hình key và muốn smoke test:

```bash
./mvnw "-Dai.smoke=true" "-Dtest=AiApiSmokeTest#storeChatUsesSemanticProductSearchAndRetrievedPolicy" test
```

## Profile production

Profile `prod` yêu cầu `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và `AI_API_KEY`. Khác biệt so với local:

- Hibernate dùng `ddl-auto: validate` — không tự tạo/sửa bảng, database phải có sẵn đúng schema.
- Vector store không tự khởi tạo (`initialize-schema: false`, `schema-validation: true`) — bảng `vector_store` phải tồn tại trước.
- Thymeleaf cache bật.

Cách chuẩn bị schema cho `prod`: chạy ứng dụng một lần với profile mặc định hoặc `dev` trỏ vào đúng database production để Hibernate tạo bảng và ETL tạo bảng `vector_store` (hoặc áp dụng các script trong `src/main/resources/db/`, gồm `vector_store_mariadb.sql`), rồi mới khởi động lại với profile `prod`. Chỉ chạy production khi database đã được sao lưu.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod
```

## Cấu trúc dự án

```
src/main/java/iuh/fit/demoprj/
├── controller/      # Web controller: shop, giỏ hàng, đơn hàng, thanh toán, admin
├── service/         # Nghiệp vụ: đơn hàng, thanh toán (VNPay), mail, AI chat, metrics
├── repository/      # Spring Data JPA
├── model/           # Entity + enum
├── ai/              # Cấu hình Spring AI, vector store, ETL
├── security/        # Spring Security, CSRF, đăng nhập
└── metrics/         # Counter Prometheus cho đơn hàng/thanh toán
src/main/resources/
├── templates/       # Thymeleaf: shop, admin, thanh toán, email
├── static/          # CSS/JS (đường dẫn có fingerprint, cache 1 năm)
├── db/              # Script SQL: seed-homegear.sql, vector_store_mariadb.sql, ...
├── application.properties        # Profile mặc định (AI tắt)
├── application-dev.yml           # Profile dev: AI + vector store, ddl-auto update
└── application-prod.yml          # Profile prod: ddl-auto validate
```

## Xử lý lỗi thường gặp

| Lỗi / hiện tượng | Nguyên nhân và cách xử lý |
| --- | --- |
| `java -version` không hiện 17 | Sai JDK. Trỏ `JAVA_HOME` sang JDK 17 rồi chạy lại. |
| `Port 8080 is already in use` | Cổng 8080 đã có ứng dụng khác. Dừng ứng dụng đó, hoặc chạy shop ở cổng khác: thêm `-Dserver.port=8081` vào lệnh chạy. |
| `Access denied for user 'root'@'localhost'` | Sai mật khẩu database. Sửa `DB_PASSWORD` trong `.env` theo mật khẩu root MariaDB trên máy bạn. |
| `Unknown database 'demoprj'` | Chưa tạo database. Chạy lệnh `CREATE DATABASE` ở bước 2. |
| Lần chạy đầu tiên rất lâu | Bình thường: Maven đang tải dependency (~200 MB). Cần mạng ổn định, chờ vài phút. |
| Chat báo "dịch vụ AI chưa được bật" | Đang chạy profile mặc định (AI tắt). Chạy lại với profile `dev` và cấu hình `AI_API_KEY`. |
| Thanh toán VNPay xong nhưng đơn không chuyển sang đã thanh toán | IPN chưa về được server. Kiểm tra `PAYMENT_BASE_URL` và URL IPN đã đăng ký trong portal VNPay — xem mục [Thanh toán](#thanh-toán). |
| Quên mật khẩu tài khoản local | Dùng chức năng quên mật khẩu trên trang đăng nhập (cần cấu hình mail), hoặc reset trực tiếp trong database. |

## Ghi chú thêm

- Metrics Prometheus: endpoint `/actuator/prometheus` mở công khai (không cần đăng nhập), dùng cho Alloy/Grafana. Endpoint `/actuator/health` không public — kiểm tra ứng dụng sống hay không bằng trang chủ `/`.
- Lịch sử chat lưu trong bộ nhớ tiến trình, tối đa 20 tin nhắn; mất khi ứng dụng khởi động lại. Chat khách vãng lai không tiếp nối sau khi đăng nhập.
- Tồn kho trừ ngay khi tạo đơn (trước khi thanh toán). Đơn VNPay quá 30 phút chưa thanh toán sẽ tự hủy và hoàn tồn kho; hủy đơn thủ công (khách hoặc admin) cũng hoàn tồn kho.
- Miễn phí vận chuyển cho đơn từ 500.000đ, phí ship mặc định 30.000đ.
