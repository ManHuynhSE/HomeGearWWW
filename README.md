# HomeGear

Ứng dụng thương mại điện tử thiết bị gia đình, xây dựng bằng Spring Boot, Thymeleaf, Spring Data JPA và MariaDB. Có thể chạy local trực tiếp, không cần Docker.

## Yêu cầu

- JDK 17
- MariaDB đang chạy trên máy
- PowerShell trên Windows (các lệnh bên dưới dùng Maven Wrapper đi kèm dự án)
- API key Google AI nếu muốn bật chatbot và tìm kiếm ngữ nghĩa

## 1. Tạo database

Kết nối MariaDB bằng HeidiSQL, DBeaver hoặc MariaDB client rồi chạy:

```sql
CREATE DATABASE demoprj
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;
```

Ứng dụng tự tạo/cập nhật các bảng nghiệp vụ ở chế độ local. Không cần cài Maven riêng; dự án có `mvnw.cmd`.

## 2. Cấu hình môi trường

Tạo file `.env` từ mẫu:

```powershell
Copy-Item .env.example .env
```

Mở `.env`, điền thông tin MariaDB của máy. `AI_API_KEY` chỉ cần thiết khi chạy AI:

```properties
DB_URL=jdbc:mariadb://localhost:3306/demoprj
DB_USERNAME=root
DB_PASSWORD=mat-khau-mariadb
AI_API_KEY=google-ai-api-key
```

Không commit `.env`; file này đã được Git ignore. Có thể bỏ qua hoặc để trống `AI_API_KEY` nếu chỉ chạy các tính năng cửa hàng không dùng AI.

`TRACKING_SALT` dùng để băm session ID cho tracking. Hãy thay giá trị mẫu bằng chuỗi bí mật ngẫu nhiên dài ít nhất 32 ký tự và giữ ổn định qua các lần chạy; không dùng lại API key hoặc mật khẩu database. Nếu chưa cấu hình salt, tracking sẽ bỏ qua sự kiện thay vì lưu session ID chưa được băm.

### Cấu hình ảnh Amazon S3

Điền `S3_BUCKET` và `AWS_REGION` trong `.env`. Ứng dụng dùng AWS SDK default credential provider chain; trên máy phát triển có thể cấu hình AWS CLI profile (`AWS_PROFILE`) hoặc biến môi trường AWS credentials, còn trên AWS nên gắn IAM role cho máy chạy ứng dụng. Không đặt access key/secret key trong source, README hay Git.

Bucket được chọn là public-read cho object ảnh sản phẩm: bật public access chỉ ở bucket cần thiết, không cấp quyền list bucket và không dùng ACL public. Bucket policy chỉ nên cho `s3:GetObject` trên `arn:aws:s3:::<bucket>/products/*`; IAM role/user của ứng dụng chỉ cần `s3:PutObject` và `s3:DeleteObject` trên cùng prefix. Việc ghi/xóa luôn do backend thực hiện; trình duyệt không nhận AWS credentials. Với môi trường production, nên chuyển sang CloudFront + bucket private để tăng bảo mật và khả năng cache.

Trong trang quản trị, chọn tối đa 5 ảnh JPEG/PNG/WebP, mỗi ảnh không quá 5 MB. Có thể đặt ảnh chính và xóa ảnh cũ; ảnh chính được đồng bộ vào `products.image_url` để giữ tương thích với các màn hình hiện tại, còn toàn bộ gallery và object key được quản lý trong `product_images`. Các ảnh cũ ở `products.image_url` được chuyển vào gallery tự động khi ứng dụng khởi động.

Bucket policy public-read mẫu (thay `<bucket>` bằng đúng tên bucket):

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "PublicReadProductImages",
    "Effect": "Allow",
    "Principal": "*",
    "Action": "s3:GetObject",
    "Resource": "arn:aws:s3:::<bucket>/products/*"
  }]
}
```

IAM policy gắn vào role/user của ứng dụng:

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Action": ["s3:PutObject", "s3:DeleteObject"],
    "Resource": "arn:aws:s3:::<bucket>/products/*"
  }]
}
```

## 3. Chạy ứng dụng

**Chạy cơ bản, AI tắt:**

```powershell
.\mvnw.cmd spring-boot:run
```

**Chạy với AI và vector store:**

```powershell
.\mvnw.cmd "-Dspring-boot.run.profiles=dev" spring-boot:run
```

Sau khi ứng dụng khởi động, mở <http://localhost:8080>.

Khi database chưa có tài khoản, ứng dụng chỉ tạo tài khoản quản trị nếu bạn cấu hình sẵn trong `.env`:

```text
ADMIN_SEED_EMAIL=admin@example.com
ADMIN_SEED_PASSWORD=<mật khẩu mạnh, tối thiểu 12 ký tự>
```

Nếu để trống cả hai, ứng dụng không tạo tài khoản admin nào. Hãy dùng cách này cho lần thiết lập đầu tiên, đổi mật khẩu sau khi đăng nhập lần đầu, rồi xóa hai dòng trên khỏi `.env`.

## 4. Dữ liệu mẫu

Nếu bảng tài khoản chưa có dữ liệu và bạn đã cấu hình `ADMIN_SEED_EMAIL`/`ADMIN_SEED_PASSWORD`, ứng dụng tạo tài khoản Admin từ cấu hình đó (không cấu hình thì không tạo tài khoản admin nào). Nếu bảng danh mục trống, ứng dụng tạo hai danh mục và sản phẩm mẫu. Có thể nạp thêm catalog bằng `src/main/resources/db/seed-homegear.sql` sau lần chạy đầu tiên, khi các bảng đã được tạo.

Nếu chạy profile `dev` và đã có vector dữ liệu trước khi nạp catalog mẫu, gọi endpoint quản trị `POST /admin/ai/reindex` sau khi seed để cập nhật chỉ mục. Nếu chưa có vector dữ liệu, ứng dụng tự chạy ETL khi khởi động.

## AI và vector store

Profile `dev` bật Google Gemini và MariaDB Vector Store. Cần cấu hình `AI_API_KEY`; các lệnh embedding/chat có thể dùng quota của Google AI. Khi ứng dụng khởi động, nếu bảng `vector_store` chưa có dòng nào, ETL sản phẩm và chính sách sẽ tự chạy nền. Chờ log `AI vector reindex completed` trước khi kiểm tra tìm kiếm. Nếu bảng đã có dữ liệu, startup không xóa hoặc nạp lại.

Vector store dùng model `gemini-embedding-001`, 768 chiều và bảng `vector_store`. Đổi model hoặc số chiều cần tạo bảng tương thích và nạp lại dữ liệu. Có thể chủ động nạp lại bằng endpoint chỉ dành cho Admin: `POST /admin/ai/reindex`.

Chat cửa hàng truy xuất tối đa bốn đoạn chính sách ở mỗi lượt, ngưỡng tương đồng 0.65. Điều này bổ sung căn cứ cho câu trả lời nhưng phát sinh embedding/search ở mỗi lượt.

Bài kiểm thử semantic search/RAG gọi provider thật và tiêu thụ quota; chỉ chạy khi đã cấu hình khóa và muốn thực hiện smoke test:

```powershell
.\mvnw.cmd "-Dai.smoke=true" "-Dtest=AiApiSmokeTest#storeChatUsesSemanticProductSearchAndRetrievedPolicy" test
```

## Kiểm thử

```powershell
.\mvnw.cmd test
```

Các bài kiểm thử tích hợp cần kết nối MariaDB theo cấu hình trong `.env`.

## Profile production

Profile `prod` yêu cầu `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` và `AI_API_KEY`; Hibernate dùng `ddl-auto: validate`, vector schema không tự khởi tạo. Trước khi chạy, cần chuẩn bị đầy đủ schema nghiệp vụ và áp dụng các script:

- `src/main/resources/db/product_active.sql`
- `src/main/resources/db/product_images_s3.sql`
- `src/main/resources/db/vector_store_mariadb.sql`

Chỉ chạy production khi database đã được sao lưu và schema đã sẵn sàng.

Lệnh chạy profile production:

```powershell
.\mvnw.cmd "-Dspring-boot.run.profiles=prod" spring-boot:run
```

## Ghi chú triển khai

- Lịch sử chat lưu trong bộ nhớ tiến trình, tối đa 20 tin nhắn; mất khi ứng dụng khởi động lại. Chat Guest không tiếp nối sau khi đăng nhập.
- Endpoint chat yêu cầu CSRF và giới hạn 10 yêu cầu/phút theo tài khoản hoặc IP khách vãng lai. Giới hạn được lưu trong từng tiến trình; nếu triển khai nhiều instance, cần dùng rate-limit store dùng chung.
- Input chat tối đa 500 ký tự; provider timeout 30 giây; số lần gọi tool và output token được giới hạn.
- Tool audit log ghi tên tool và ID tài khoản, không ghi nội dung yêu cầu.
- API key lấy từ `AI_API_KEY`; không lưu khóa trong source code.
