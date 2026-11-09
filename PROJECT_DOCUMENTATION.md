# Tài liệu kỹ thuật dự án HomeGear

> Tài liệu này mô tả hành vi được thể hiện trong mã nguồn và cấu hình hiện có. Giá trị phụ thuộc môi trường (DB, khóa API, SMTP, S3, VNPay) phải được cung cấp lúc chạy; không ghi lại nội dung bí mật từ `.env`.

## 1. Tổng quan kiến trúc và công nghệ

### 1.1 Mục đích

HomeGear là ứng dụng thương mại điện tử thiết bị gia đình. Khách duyệt và tìm sản phẩm, quản lý giỏ hàng, tạo đơn, thanh toán COD hoặc VNPay; người dùng có tài khoản quản lý hồ sơ, địa chỉ và đơn hàng. Quản trị viên quản lý catalog, khách hàng, đơn hàng, báo cáo doanh thu và phân tích tương tác sản phẩm. Ứng dụng còn có chatbot tư vấn cửa hàng và trợ lý AI quản trị.

Ứng dụng được triển khai theo dạng **Spring Boot monolith**: một tiến trình phục vụ cả trang Thymeleaf, API JSON, xử lý nghiệp vụ và truy cập dữ liệu. Các tích hợp bên ngoài được gọi trực tiếp từ server, không có service/microservice riêng trong mã nguồn.

### 1.2 Công nghệ và tích hợp

| Thành phần | Công nghệ/phiên bản thể hiện trong cấu hình | Vai trò |
|---|---|---|
| Runtime | Java 17 | Runtime và target compile (`pom.xml`) |
| Framework | Spring Boot 4.1.2 | Web, cấu hình, lifecycle và auto-configuration |
| Web/UI | Spring MVC, Thymeleaf, JavaScript/CSS tĩnh | Controller trả HTML template; một số endpoint trả JSON |
| ORM/dữ liệu | Spring Data JPA, Hibernate | Entity/repository và transaction |
| CSDL nghiệp vụ | MariaDB JDBC; README yêu cầu MariaDB 11+ | Tài khoản, sản phẩm, đơn hàng, thanh toán, event tracking |
| Bảo mật | Spring Security, form login, BCrypt | Session đăng nhập, role authorization, CSRF |
| Validation | Jakarta Bean Validation / Spring Validation | DTO AI và cấu hình tracking; nhiều rule nghiệp vụ được kiểm tra thủ công trong Service |
| Email | Spring Boot Mail, Gmail SMTP qua cấu hình | Email đặt lại mật khẩu và xác nhận đơn |
| Metrics | Spring Boot Actuator, Micrometer Prometheus | Health/info/Prometheus và business metrics |
| AI chat | Spring AI 2.0.2, Google GenAI; `gemini-3.5-flash-lite` | Chat đồng bộ, tool calling |
| AI embedding | Google GenAI `gemini-embedding-001`, 768 chiều | Vector hóa chính sách và tài liệu sản phẩm |
| Vector store | Spring AI MariaDB Vector Store, cosine similarity | Tìm chính sách và tìm sản phẩm ngữ nghĩa |
| Thanh toán | VNPay API 2.1.0, sandbox URL cấu hình mặc định | Redirect thanh toán, return URL và IPN ký HMAC SHA512 |
| Ảnh | AWS SDK for Java v2, BOM 2.31.54, Amazon S3 | Upload/xóa ảnh sản phẩm |
| Thư viện tiện ích | Lombok (optional) | Annotation processing |
| Kiểm thử | Spring Boot Test, Spring MVC Test, Spring Security Test, H2 test scope | Kiểm thử tự động; cấu hình thực thi từng test nằm trong `src/test` |

Các dependency Spring Boot và MariaDB driver không khai báo version riêng tại dependency; version được quản lý bởi BOM/parent tương ứng. Vì vậy không suy ra version thực tế của driver từ `pom.xml`.

### 1.3 Cấu trúc source

| Thư mục | Trách nhiệm |
|---|---|
| `src/main/java/iuh/fit/demoprj/controller` | MVC Controller storefront, tài khoản, giỏ hàng, checkout, admin, thanh toán |
| `src/main/java/iuh/fit/demoprj/service` | Logic nghiệp vụ account, catalog, orders, payments, mail, ảnh và metrics |
| `src/main/java/iuh/fit/demoprj/model/entity` | JPA entities của catalog, account, order, payment |
| `src/main/java/iuh/fit/demoprj/model/enums` | Role và nhãn trạng thái |
| `src/main/java/iuh/fit/demoprj/repository` | Spring Data JPA interface và truy vấn |
| `src/main/java/iuh/fit/demoprj/config` | Security, S3 client, khởi tạo dữ liệu |
| `src/main/java/iuh/fit/demoprj/storage` | Adapter lưu ảnh lên S3 |
| `src/main/java/iuh/fit/demoprj/ai` | Cấu hình AI, web API, tools, rate limit, RAG/vector index |
| `src/main/java/iuh/fit/demoprj/tracking` | Ghi event sản phẩm, định danh session ẩn danh, analytics quản trị |
| `src/main/resources/templates` | Giao diện Thymeleaf, gồm storefront/account/admin |
| `src/main/resources/static` | CSS, chat frontend và tracking click |
| `src/main/resources/prompts` | System prompt riêng cho store assistant/admin assistant |
| `src/main/resources/ai/policies` | Tài liệu chính sách dùng làm corpus RAG |
| `src/main/resources/db` | SQL tạo một số bảng/cột, seed catalog và vector store |
| `src/main/resources/application*.yml`, `application.properties` | Cấu hình mặc định và profile dev/prod |

Kiến trúc có các lớp Controller → Service → Repository → Entity/Database; các Controller MVC đồng thời chuẩn bị Model cho Thymeleaf. Một số API AI/tracking dùng REST Controller và DTO/record. Không có lớp DTO thống nhất cho toàn bộ form storefront; nhiều form binding bằng `@RequestParam`.

### 1.4 Sơ đồ tổng quan

```mermaid
flowchart LR
    Browser["Trình duyệt<br/>Thymeleaf, JS, CSS"]
    App["HomeGear Spring Boot monolith<br/>MVC, REST, Security"]
    Services["Service nghiệp vụ<br/>Account, Catalog, Order, Payment, AI, Tracking"]
    MariaDB[("MariaDB<br/>JPA tables + vector_store")]
    Gemini["Google Gemini API<br/>chat + embeddings"]
    VNPay["VNPay<br/>redirect + IPN"]
    S3["Amazon S3<br/>ảnh sản phẩm"]
    SMTP["Gmail SMTP<br/>email"]
    Prom["Prometheus scraper<br/>Actuator endpoint"]

    Browser -->|"HTTP / HTML / JSON"| App
    App --> Services
    Services -->|"JPA / SQL"| MariaDB
    Services -->|"chat, embeddings"| Gemini
    Services -->|"tạo payment URL"| VNPay
    VNPay -->|"IPN callback"| App
    App -->|"upload / delete"| S3
    App -->|"SMTP"| SMTP
    Prom -->|"/actuator/prometheus"| App
    App -->|"HTML / JSON / redirect"| Browser
```

## 2. Chức năng và luồng nghiệp vụ

### 2.1 Danh mục chức năng và entry point

Các endpoint bên dưới là route được ánh xạ trong Controller. Hành vi truy cập còn chịu ảnh hưởng của `SecurityConfig`.

| Chức năng | Mô tả | Endpoint/entry point chính |
|---|---|---|
| Trang chủ và catalog | Sản phẩm mới, bán chạy; lọc từ khóa/danh mục/khoảng giá/tồn kho, phân trang và sắp xếp | `GET /`, `GET /products`, `GET /products/suggestions`, `GET /products/{id}`, `GET /san-pham/{slugAndId}` |
| Đăng nhập/đăng ký | Form login Spring Security; tạo tài khoản Customer | `GET/POST /login`, `GET/POST /register` |
| Hồ sơ tài khoản | Cập nhật thông tin, đổi mật khẩu | `GET /account`, `GET /account/profile`, `POST /account/profile`, `POST /account/password` |
| Sổ địa chỉ | Thêm/sửa/xóa địa chỉ, đặt mặc định | `GET/POST /account/addresses`, `POST /account/addresses/{id}/edit`, `/delete`, `/default` |
| Quên/đặt lại mật khẩu | Token ngẫu nhiên, gửi email, thời hạn cấu hình | `GET/POST /forgot-password`, `GET/POST /reset-password` |
| Giỏ hàng | Lưu giỏ trong HTTP session; thêm, cập nhật, xóa; loại sản phẩm không còn bán | `POST /cart/add/{id}`, `GET /cart`, `POST /cart/update`, `POST /cart/remove/{id}` |
| Checkout và đơn khách hàng | Tính phí ship, xác thực dữ liệu giao hàng, tạo đơn; xem/hủy đơn | `GET/POST /checkout`, `GET /checkout/success/{id}`, `GET /orders`, `GET /orders/{id}`, `POST /orders/{id}/cancel` |
| VNPay | Redirect thanh toán, hiển thị return, poll trạng thái, IPN, thanh toán lại | `GET /checkout/pay/{orderId}`, `GET /payment/return`, `GET /payment/status`, `GET/POST /payment/ipn/vnpay` |
| Quản trị catalog | CRUD danh mục/sản phẩm, ẩn/hiện, bulk action và quản lý gallery ảnh | `/admin/categories/*`, `/admin/products/*`, `/admin/api/products/*`, `/admin/api/categories/{id}` |
| Quản trị khách hàng/đơn | Sửa/xóa Customer, xem đơn, đổi status, xuất CSV, hóa đơn | `/admin/customers/*`, `/admin/orders/*`, `GET /admin/orders/export-csv` |
| Dashboard/analytics | KPI, doanh thu, sản phẩm bán chạy, funnel và engagement | `GET /admin` |
| Chatbot cửa hàng | Hỏi đáp sản phẩm, chính sách, đơn của khách hiện tại | `POST /api/chat`, `POST /api/chat/conversation` |
| Trợ lý AI quản trị | Truy vấn báo cáo tổng hợp qua tools chỉ đọc | `GET /admin/assistant`, `POST /api/admin/assistant`, `POST /api/admin/assistant/conversation` |
| Vector index | Reindex sản phẩm và chính sách khi bật vector store | `POST /admin/ai/reindex` |
| Tracking | Ghi click sản phẩm từ trình duyệt; view/add-to-cart được ghi server-side | `POST /api/track`; sự kiện bổ sung từ `HomeController` và `CartController` |
| Health/metrics | Actuator health/info/Prometheus | `/actuator/health`, `/actuator/info`, `/actuator/prometheus` |

Admin catalog API đầy đủ: `GET /admin/api/products/{id}`, `GET /admin/api/products/{id}/images`, `DELETE /admin/api/products/{productId}/images/{imageId}`, `POST /admin/api/products/{productId}/images/{imageId}/primary`, `POST /admin/api/products/{id}/toggle-active`, `GET /admin/api/categories/{id}`, `GET /admin/api/customers/{id}`. Toggle active tồn tại ở cả form route `/admin/products/{id}/toggle-active` và JSON API.

Các thao tác quản trị qua form gồm `POST /admin/categories/save`, `/admin/categories/delete/{id}`, `/admin/products/save`, `/admin/products/delete/{id}`, `/admin/customers/save`, `/admin/customers/delete/{id}`, `/admin/orders/{id}/status`, `/admin/products/bulk`; các trang xem gồm `/admin`, `/admin/orders/{id}`, `/admin/orders/{id}/invoice`, `/admin/assistant`.

### 2.2 Luồng xem và tìm sản phẩm

1. `HomeController.home()` lấy 6 sản phẩm mới qua `CatalogService.getNewArrivals()` và 6 sản phẩm bán chạy qua `OrderItemRepository.findBestSellingProducts()`, rồi gom ảnh chính để render `home.html`.
2. `HomeController.products()` chuẩn hóa `sort` vào `priceAsc`, `priceDesc`, `newest`, `bestSelling`; page âm được đưa về 0, page vượt tổng số trang được đưa về trang cuối. Page size cố định 12.
3. `CatalogService.searchCatalog()` từ chối giá âm hoặc `minPrice > maxPrice`; repository chỉ trả sản phẩm `active=true`, áp dụng filters, và khi chọn `bestSelling` thì sắp theo tổng quantity của các order item thuộc đơn không bị hủy.
4. Gợi ý tìm kiếm chỉ chạy khi keyword sau trim dài ít nhất 2 ký tự, trả tối đa 7 sản phẩm active.
5. Chi tiết sản phẩm chỉ tìm sản phẩm active. URL SEO parse ID ở phần cuối slug; slug cũ hợp lệ được redirect về canonical path. Trang detail ghi event `PRODUCT_VIEW`, lấy gallery/related products và rút ngắn meta description tối đa 160 ký tự.

### 2.3 Luồng checkout COD

1. Cart nằm trong `HttpSession` dưới key `cart`, dạng map `productId → quantity`; không phải entity cart trong DB.
2. `GET /checkout` yêu cầu cart không rỗng, tạo/giữ `checkoutToken` UUID trong session, điền địa chỉ mặc định hoặc dữ liệu hồ sơ nếu có, rồi lọc sản phẩm không active/xóa khỏi cart.
3. `POST /checkout` yêu cầu đăng nhập và token gửi lên phải khớp token session. Payment method chỉ nhận COD/VNPAY trong `OrderService`; riêng Controller kiểm tra flag khả dụng.
4. `OrderService.checkout()` chuẩn hóa và kiểm tra dữ liệu, tìm account, kiểm tra idempotency theo token (khóa pessimistic trên lần đọc thứ hai), tải từng sản phẩm active bằng repository có khóa ghi, kiểm tra tồn kho, tính subtotal/ship, trừ kho, lưu `CustomerOrder` cùng `OrderItem` trong transaction.
5. COD có status ban đầu `NEW`, `paymentStatus=UNPAID`; session cart/token được xóa sau khi tạo/tái sử dụng order. Có thể lưu địa chỉ bổ sung. Email xác nhận được gửi fail-soft; thành công hay thất bại không đảo transaction đơn.
6. Người mua được redirect tới `/checkout/success/{id}`; `OrderService.findOrderForCustomer()` giới hạn truy vấn theo cả order ID và email đăng nhập.

```mermaid
sequenceDiagram
    actor Customer as Khách hàng
    participant Browser as Trình duyệt
    participant Cart as CartController
    participant Order as OrderService
    participant DB as MariaDB
    participant Mail as MailService

    Customer->>Browser: Gửi checkoutToken, địa chỉ, COD
    Browser->>Cart: POST /checkout
    Cart->>Cart: So token trong session và kiểm tra COD enabled
    Cart->>Order: checkout(email, cart, delivery, token, COD)
    Order->>DB: Tìm account và kiểm tra token idempotency
    Order->>DB: Khóa sản phẩm active, xác minh tồn kho
    Order->>Order: Tính tổng và phí ship, trừ tồn kho
    Order->>DB: Lưu CustomerOrder và OrderItem trong transaction
    DB-->>Order: Đơn đã lưu
    Cart->>Cart: Xóa cart và checkoutToken khỏi session
    Cart->>Mail: Gửi email xác nhận theo best-effort
    Cart-->>Browser: Redirect /checkout/success/{id}
    Browser-->>Customer: Hiển thị kết quả đơn hàng
```

### 2.4 Luồng thanh toán VNPay

1. Checkout tạo đơn `AWAITING_PAYMENT`, vẫn trừ tồn kho, `paymentStatus=UNPAID`, rồi `PaymentService.createPaymentUrl()` tạo `Payment` PENDING với `txnRef` mới. Các attempt PENDING cũ của cùng order được đổi EXPIRED.
2. `VnpayProvider` tạo URL với số tiền VND nhân 100, timestamp theo `Asia/Ho_Chi_Minh`, ngày hết hạn, query theo key sort và chữ ký HMAC SHA512; trình duyệt được redirect sang VNPay.
3. Return URL `/payment/return` chỉ xác minh/đọc trạng thái và render `payment-result`; **không** cập nhật order. Khi IPN chưa đến, kết quả có thể `PROCESSING`; giao diện có thể poll endpoint `/payment/status?txnRef=...`.
4. IPN GET/POST được `PaymentController` chuyển sang `PaymentService.handleCallback()`. Chỉ callback có signature hợp lệ, `txnRef` đã lưu và số tiền đúng mới được xử lý; IPN lặp SUCCESS là idempotent.
5. Giao dịch thành công đưa payment thành SUCCESS. Nếu order còn `AWAITING_PAYMENT`, order chuyển `NEW`, `paymentStatus=PAID`, email xác nhận được gửi best-effort. Nếu order đã bị hủy/hết hạn, không hồi sinh đơn; payment vẫn được ghi nhận PAID để đối soát.
6. Giao dịch thất bại đổi payment FAILED và order.paymentStatus FAILED. Job `expireStaleAwaitingPayments()` chạy mỗi 5 phút, hủy đơn online quá hạn theo cấu hình mặc định 30 phút, đổi PENDING thành EXPIRED và hoàn kho.

```mermaid
sequenceDiagram
    actor Customer as Khách hàng
    participant App as HomeGear
    participant DB as MariaDB
    participant VNPay as VNPay

    Customer->>App: POST /checkout chọn VNPAY
    App->>DB: Lưu order AWAITING_PAYMENT và trừ kho
    App->>DB: Lưu payment PENDING, txnRef, amount
    App-->>Customer: Redirect tới payment URL đã ký
    Customer->>VNPay: Thanh toán
    VNPay-->>Customer: Return URL /payment/return
    Customer->>App: GET return; chỉ xem trạng thái
    App-->>Customer: PROCESSING hoặc kết quả hiện tại
    VNPay->>App: IPN /payment/ipn/vnpay
    App->>App: Kiểm tra HMAC, txnRef, số tiền, mã kết quả
    App->>DB: Cập nhật Payment và CustomerOrder
    App-->>VNPay: RspCode xác nhận hoặc lỗi
    Customer->>App: Poll /payment/status?txnRef=...
    App->>DB: Đọc trạng thái order/payment
    App-->>Customer: SUCCESS, FAILED hoặc PROCESSING
```

### 2.5 Đơn hàng, hủy và quản trị

- Khách chỉ xem order thuộc tài khoản hiện tại. Khách chỉ hủy khi status `NEW` hoặc `AWAITING_PAYMENT`; hủy hoàn số lượng từng `OrderItem` về kho và đặt `CANCELLED`.
- `AdminService` cho phép các chuyển trạng thái: `NEW → CONFIRMED/CANCELLED`; `AWAITING_PAYMENT → NEW/CANCELLED`; `CONFIRMED → SHIPPING/CANCELLED`; `SHIPPING → COMPLETED/CANCELLED`. `COMPLETED` và `CANCELLED` là trạng thái cuối; yêu cầu cập nhật trùng status là no-op.
- Mọi chuyển sang `CANCELLED` từ Admin cũng hoàn kho. Xóa sản phẩm đã có trong order item và xóa Customer đã có đơn hàng đều bị từ chối.
- Dashboard lọc order theo từ khóa/status/ngày, tính doanh thu chỉ từ `COMPLETED`, top seller loại đơn `CANCELLED`, và ghép analytics từ `AnalyticsService`.
- CSV xuất UTF-8 BOM, quote các trường có comma/quote/newline và đổi double quote thành hai quote; invoice render `admin-invoice.html`.

### 2.6 Các luồng hỗ trợ

- **Account:** `AccountController` → `AccountService` → `UserAccountRepository` / `CustomerAddressRepository`. Sổ địa chỉ luôn truy vấn bằng `customerId` của email đã xác thực; xóa địa chỉ mặc định sẽ chọn địa chỉ đầu tiên còn lại làm mặc định.
- **Reset password:** request không tiết lộ email có tồn tại hay không. Nếu account tồn tại, xóa token cũ của account, lưu token UUID 32 ký tự hex với hết hạn mặc định 30 phút và gửi email. Reset xác nhận token còn hạn/chưa dùng, mật khẩu tối thiểu 8 ký tự, khớp xác nhận; sau đó hash BCrypt và xóa toàn bộ reset token của account.
- **Ảnh sản phẩm:** `ProductImageService` giới hạn 5 ảnh/sản phẩm. `S3ImageStorage` kiểm tra header bytes để chỉ nhận JPEG/PNG/WebP hợp lệ, tối đa 5 MiB/ảnh; upload xóa các object vừa tạo nếu bước persist thất bại. Spring multipart giới hạn 5 MB/file và 25 MB/request.
- **Tracking:** view và add-to-cart được phát sinh server-side; click đến từ `tracker.js` và được nhận qua `/api/track`. `TrackingService` xử lý bất đồng bộ, loại admin/bot, chỉ ghi sản phẩm active; view/click chống trùng theo user/session trong khoảng cấu hình.
- **AI:** giao diện chat ở `chat-widget.html` gọi REST bằng `chat.js`; store chat và admin chat dùng prompt, conversation ID, tools và authorization khác nhau.

## 3. Tương tác giữa lớp và thành phần

### 3.1 Phân công trách nhiệm

| Lớp/thành phần | Vai trò trong luồng |
|---|---|
| `HomeController`, `CartController`, `OrderController`, `AdminController` | Nhận HTTP request, bind form/query, tạo Model/redirect và điều phối Service |
| `ChatController`, `AdminAssistantController`, `TrackingController`, `PaymentController` | REST JSON/callback và mã HTTP response |
| `SecurityConfig` | Route authorization, form login/logout, CSRF mặc định |
| `AccountService`, `CatalogService`, `OrderService`, `PaymentService`, `AdminService` | Quy tắc nghiệp vụ, validation thủ công, transaction |
| `ProductImageService`, `MailService`, `S3ImageStorage` | Orchestration ảnh, email và adapter S3 |
| `*Repository` | Truy vấn JPA, query tổng hợp, khóa ghi và projections |
| `Product`, `CustomerOrder`, `Payment`, `UserAccount`, ... | Persistence model; quan hệ và field mapping bằng JPA |
| `GlobalModelAttributes` | Bổ sung danh mục, user/role, số lượng cart, contact/payment config cho các trang MVC |
| `ProductCatalogChangedEvent` / `CategoryCatalogChangedEvent` | Event từ `CatalogService`; listener cập nhật vector store sau transaction commit |
| `TrackingContextFactory` / `TrackingService` | Tạo context đã pseudonymize, phát sinh và lưu sự kiện tracking |
| `AiConfig` / `AiChatService` | Tạo client chat cấu hình riêng, advisors, tools; gọi model đồng bộ và phân loại lỗi |

Dependency chính theo module:

- **Catalog:** `HomeController`/`AdminController` → `CatalogService` → `ProductRepository`, `CategoryRepository`, `OrderItemRepository`. `ProductImageService` xử lý ảnh riêng. Catalog publish domain event để AI index đồng bộ sau commit.
- **Order/payment:** `CartController` → `OrderService` → account/product/order repositories; `PaymentService` → payment/order/product repositories + `PaymentProvider`; `VnpayProvider` triển khai chữ ký/query URL. `AdminService` quản lý state transition và báo cáo.
- **AI:** Web Controller → `ChatRateLimiter` + `ConversationIdResolver` → `AiChatService` → `ChatClient` có `ToolCallingAdvisor`, `MessageChatMemoryAdvisor`, và (khi bật) `QuestionAnswerAdvisor` → tool class → Service/Repository.
- **Tracking analytics:** `HomeController`/`CartController` hoặc `/api/track` → context factory/rate limiter → async `TrackingService` → `ProductEventRepository`. `AnalyticsService` kết hợp event counts, order-item purchase quantity và catalog để tạo báo cáo.

### 3.2 Class diagram module đặt hàng/thanh toán

```mermaid
classDiagram
    class CartController {
      +add(productId, quantity, intent)
      +checkoutPage()
      +checkout(checkoutToken, delivery, paymentMethod)
      +checkoutSuccess(orderId)
    }
    class OrderService {
      +checkout(email, cart, delivery, token, paymentMethod)
      +findOrderForCustomer(id, email)
      +cancelOrder(id, email)
    }
    class PaymentService {
      +createPaymentUrl(order, providerCode, clientIp)
      +handleCallback(providerCode, params, rawResponse)
      +paymentStatusByTxnRef(txnRef)
      +expireStaleAwaitingPayments()
    }
    class PaymentProvider {
      <<interface>>
      +providerCode()
      +createPaymentUrl(order, payment, clientIp)
      +verifyCallback(params)
    }
    class VnpayProvider {
      +createPaymentUrl(order, payment, clientIp)
      +verifyCallback(params)
    }
    class CustomerOrder {
      +status
      +paymentStatus
      +total
      +addItem(item)
    }
    class OrderItem {
      +quantity
      +unitPrice
      +getSubtotal()
    }
    class Payment {
      +txnRef
      +amount
      +status
      +setRawResponse(rawResponse)
    }
    class Product {
      +stock
      +active
    }
    class CustomerOrderRepository {
      <<interface>>
      +findByCheckoutToken(token)
      +findForCheckoutTokenByCheckoutToken(token)
      +findByIdAndCustomerEmailIgnoreCase(id, email)
    }
    class ProductRepository {
      <<interface>>
      +findForCheckoutByIdAndActiveTrue(id)
    }
    class PaymentRepository {
      <<interface>>
      +findByTxnRef(txnRef)
    }

    CartController --> OrderService
    CartController --> PaymentService
    OrderService --> CustomerOrderRepository
    OrderService --> ProductRepository
    PaymentService --> CustomerOrderRepository
    PaymentService --> PaymentRepository
    PaymentService --> PaymentProvider
    VnpayProvider ..|> PaymentProvider
    CustomerOrder "1" --> "1..*" OrderItem
    OrderItem "*" --> "1" Product
    CustomerOrder "1" --> "0..*" Payment
```

## 4. Mô hình dữ liệu, điều kiện và ràng buộc

### 4.1 Entity/table chính

| Entity/table | Dữ liệu chính và quan hệ |
|---|---|
| `UserAccount` / `user_accounts` | `id`, fullName, email, password BCrypt, role, phone, address; email unique |
| `Category` / `categories` | Danh mục; name unique |
| `Product` / `products` | name, giá `DECIMAL(15,2)`, stock, active, description (tối đa 2000), FK category |
| `ProductImage` / `product_images` | Gallery; `imageUrl`, `objectKey`, attribution/source, primary, display order; FK product |
| `ProductSpecification` / `product_specifications` | Thông số kỹ thuật; unique `(product_id, spec_key)`; FK product |
| `CustomerAddress` / `customer_addresses` | Địa chỉ giao nhận theo customer; tên 120, phone 32, detail 500; SQL bổ sung FK customer |
| `CustomerOrder` / `customer_orders` | Customer, timestamp, total, snapshot người nhận/địa chỉ, payment method/status, shipping fee, checkout token unique, status |
| `OrderItem` / `order_items` | Product, quantity, unitPrice; FK order và product; giữ đơn giá tại thời điểm đặt |
| `Payment` / `payments` | Một attempt cho một order; provider, txnRef unique, amount VND nguyên, status, response code, callback raw (tối đa 2000) |
| `PasswordResetToken` / `password_reset_tokens` | Token unique 64, account, expiresAt/createdAt/usedAt; xóa token cũ khi tạo/reset |
| `ProductEvent` / `product_events` | productId, eventType, userId nullable, sessionHash SHA-256, source, timestamp; các ID là scalar, không khai báo quan hệ JPA/FK tới product/account |
| `vector_store` | Bảng vector MariaDB tùy profile: UUID, content, metadata JSON, embedding VECTOR(768), vector index; dữ liệu AI/RAG, không phải JPA Entity nghiệp vụ |

`CustomerOrder.items` là `OneToMany` cascade ALL/orphan removal và eager. Product → gallery/specifications cascade ALL/orphan removal. Các quan hệ order/payment/product dùng `ManyToOne`; address → customer và token → account lazy.

```mermaid
erDiagram
    USER_ACCOUNTS ||--o{ CUSTOMER_ADDRESSES : owns
    USER_ACCOUNTS ||--o{ CUSTOMER_ORDERS : places
    CATEGORIES ||--o{ PRODUCTS : categorizes
    PRODUCTS ||--o{ PRODUCT_IMAGES : has
    PRODUCTS ||--o{ PRODUCT_SPECIFICATIONS : describes
    CUSTOMER_ORDERS ||--|{ ORDER_ITEMS : contains
    PRODUCTS ||--o{ ORDER_ITEMS : ordered_as
    CUSTOMER_ORDERS ||--o{ PAYMENTS : payment_attempts
    USER_ACCOUNTS ||--o{ PASSWORD_RESET_TOKENS : reset_tokens
    PRODUCTS }o..o{ PRODUCT_EVENTS : tracked_by_scalar_product_id

    USER_ACCOUNTS {
      bigint id PK
      varchar email UK
      varchar role
      varchar password
    }
    CATEGORIES {
      bigint id PK
      varchar name UK
    }
    PRODUCTS {
      bigint id PK
      bigint category_id FK
      decimal price
      int stock
      boolean active
    }
    CUSTOMER_ORDERS {
      bigint id PK
      bigint customer_id FK
      varchar checkout_token UK
      varchar status
      varchar payment_status
      decimal total
    }
    ORDER_ITEMS {
      bigint id PK
      bigint order_id FK
      bigint product_id FK
      int quantity
      decimal unit_price
    }
    PAYMENTS {
      bigint id PK
      bigint order_id FK
      varchar txn_ref UK
      bigint amount
      varchar status
    }
    PRODUCT_EVENTS {
      bigint id PK
      bigint product_id
      bigint user_id
      varchar event_type
      char session_hash
    }
```

### 4.2 Ràng buộc ở database

- Primary key tự tăng `IDENTITY` cho các entity nghiệp vụ và tracking.
- Unique: `user_accounts.email`, `categories.name`, `customer_orders.checkoutToken` (có thể null), `payments.txnRef`, `password_reset_tokens.token`, composite `product_specifications(product_id, spec_key)`.
- `nullable=false` được khai báo cho phần lớn trường bắt buộc: tên/email/password/role; category của product; product image URL; fields spec; customer/total/createdAt/status của order; order/product/quantity/unitPrice của order item; payment/provider/txnRef/amount/status; các field chính của address và tracking.
- Decimal price, total, shipping fee, unit price precision 15 scale 2. Payment amount là `Long` đơn vị VND.
- DB index tracking: `(product_id,event_type,created_at)`, `created_at`, `(session_hash,product_id,event_type,created_at)`, `(user_id,product_id,event_type,created_at)`.
- Script `product_active.sql` và `customer_accounts_and_addresses.sql` bổ sung cột/địa chỉ; `product_events.sql` có schema/index tương tự entity; `vector_store_mariadb.sql` mô tả vector dimension 768.
- Không thấy khai báo DB `CHECK` cho stock, quantity, giá dương hay trạng thái hợp lệ. Không thấy unique DB bảo đảm chỉ có một địa chỉ default trên mỗi Customer hoặc chỉ một ảnh primary cho mỗi Product; các invariant này phần lớn thuộc code.
- `product_events.product_id` và `user_id` không có FK trong Entity/DDL tracking; xóa product/account không có cascade khai báo ở tracking event table.

### 4.3 Quy tắc nghiệp vụ và validation trong code

| Miền | Điều kiện thực thi |
|---|---|
| Đăng ký | Full name/email không trống; password ít nhất 8 ký tự; email trim/lowercase và kiểm tra trùng không phân biệt hoa thường; role mặc định là `CUSTOMER`. Không thấy `@Email` hoặc giới hạn độ dài tên trong luồng register. |
| Tạo admin đầu tiên | Chỉ seed nếu bảng account trống và đồng thời có cấu hình seed email/password; password seed tối thiểu 12 ký tự. Không có admin/password demo hardcode. |
| Hồ sơ | Tên bắt buộc, tối đa 120; phone sau khi bỏ whitespace, ngoặc, dấu chấm/gạch phải khớp `0` + 9–10 số hoặc `+84` + 9–10 số; address tối đa 500, chuỗi rỗng được đổi thành null. |
| Đổi password | Phải nhập password hiện tại chính xác; password mới ít nhất 8, khớp confirm và không trùng password cũ. |
| Sổ địa chỉ | Người nhận bắt buộc ≤120; phone cùng regex; địa chỉ bắt buộc ≤500. Địa chỉ đầu tiên tự default; tạo default mới sẽ reset default cũ; xóa default chọn bản ghi đầu tiên còn lại. Có thể bỏ default hiện tại nếu còn hơn một địa chỉ. |
| Reset password | Token không dùng, chưa hết hạn; token cũ của account bị xóa khi tạo token mới; token được xóa sau reset; password ≥8 và xác nhận khớp. Hành vi chống dò email: email không tồn tại không trả trạng thái khác. |
| Tìm catalog | Giá min/max không âm; min ≤ max; filter active-only ở storefront; kết quả tối đa 12/trang; sort không hợp lệ fallback `newest`; suggestions yêu cầu ≥2 ký tự và trả tối đa 7. |
| Danh mục | Tên không trống; trùng không phân biệt hoa thường bị từ chối; không xóa khi còn sản phẩm. |
| Sản phẩm | Tên không trống; giá phải >0; stock ≥0; category phải tồn tại; trùng tên trong cùng category bị từ chối. Không có giới hạn độ dài tên hay validation mô tả trong `CatalogService`; DB description dài 2000. |
| Thông số | Tối đa 30 dòng; dòng có dạng `Tên | Giá trị | Đơn vị`; label/value bắt buộc, label ≤100, value ≤200, unit ≤40; key slug chuẩn hóa phải hợp lệ và không trùng; unit trống lưu null. |
| Xóa/ẩn sản phẩm | Product có lịch sử order item không được xóa; sản phẩm có thể inactive thay vì xóa. Bulk-delete bỏ qua item đã từng có đơn và trả số lượng deleted/skipped. |
| Gallery ảnh | Tối đa 5 ảnh mỗi sản phẩm; file tối đa 5 MiB; chỉ JPEG/PNG/WebP nhận diện qua signature bytes; image ID phải thuộc đúng product khi set primary/delete. Xóa ảnh primary sẽ chọn primary thay thế nếu còn ảnh. |
| Cart | Intent chỉ `cart` hoặc `detail`; số lượng thêm phải dương; tổng quantity sau cộng không vượt stock. Khi hiển thị giỏ, sản phẩm inactive/xóa bị loại khỏi session. Update quantity ≤0 xóa dòng; quantity > stock bị từ chối. |
| Phí ship | `freeShippingThreshold` phải >0; `flatFee` ≥0. Subtotal nhỏ hơn ngưỡng thì tính phí cố định, ngược lại miễn phí. Cấu hình mặc định 500.000 và 30.000 VND. |
| Checkout | Cần account tồn tại, token không trống/đúng chủ sở hữu; cart không rỗng; quantity mỗi dòng dương; sản phẩm active và tồn kho đủ. Người nhận bắt buộc ≤120; phone chuẩn hóa đúng regex; địa chỉ bắt buộc ≤500; cấu hình phí ship hợp lệ. Giá/stock được đọc lại từ DB, không tin client. |
| Đơn hàng | Token checkout unique trong DB để idempotency; sản phẩm được lấy bằng truy vấn `PESSIMISTIC_WRITE`; cùng token của người khác bị từ chối. Giá sản phẩm lúc đặt được snapshot vào `OrderItem.unitPrice`; tổng đơn gồm phí ship. |
| Trạng thái đơn | Chỉ các trạng thái trong bảng chuyển tiếp ở mục 2.5 được chấp nhận; `COMPLETED`/`CANCELLED` terminal. Chuyển sang hủy hoàn stock. |
| Payment | Method service-level chỉ `COD`, `VNPAY`; VNPay cần flag bật và đủ TmnCode/hash secret. Callback phải đúng signature, tìm thấy txnRef, amount khớp và kiểm tra success code; return endpoint chỉ đọc. |
| Tracking | Request `/api/track` chỉ JSON, tối đa 512 bytes, event chỉ `PRODUCT_CLICK`, ID dương, source thuộc enum; bot/admin bị bỏ qua. Click rate limit theo session hash mặc định 60/phút. `TrackingService` dedupe `PRODUCT_VIEW`/`PRODUCT_CLICK` theo cửa sổ 30 phút; ADD_TO_CART không nằm trong tập dedupe. |
| Analytics | Khoảng thời gian phải `from < to`; limit 1–100; minViews >0; trọng số click/add-to-cart không âm. Dashboard chọn 7, 30 hoặc all; giá trị khác trả HTTP 400. |
| AI request | `ChatRequest.message` không blank và tối đa 500 ký tự. Semantic search tối đa 300 ký tự, maxPrice không âm; so sánh yêu cầu 2–3 product ID dương, không trùng. |
| AI tools quản trị | Low stock threshold 0–100; tool theo ngày yêu cầu đủ ngày ISO và kết thúc không trước bắt đầu; limit kết quả sản phẩm bán chạy 1–10. |
| Cấu hình tracking | `dedupeWindowMinutes`, `retentionDays`, `rateLimitPerMinute` ≥1; weights ≥0. Thiếu `TRACKING_SALT` thì cảnh báo và session event không được ghi. |

## 5. Xác thực và phân quyền

### 5.1 Cơ chế xác thực

- Spring Security form login với trang `/login`; `AccountUserDetailsService.loadUserByUsername()` tìm email không phân biệt hoa thường, trả password hash và authority `ROLE_CUSTOMER`/`ROLE_ADMIN`.
- Password được hash bằng `BCryptPasswordEncoder` (`SecurityConfig`). Không có JWT, OAuth2 hay API key user authentication trong flow web.
- Trạng thái đăng nhập được quản lý bởi session/cookie của Spring Security; cart cũng lưu theo HTTP session.
- CSRF không bị tắt trong `SecurityConfig`; POST/DELETE từ frontend dùng token/header meta, trong đó `chat.js` và `tracker.js` đọc CSRF meta tags.
- Login thành công redirect ADMIN đến `/admin`, các role khác đến `/products`; logout redirect `/products?logout`.

### 5.2 Roles và quyền

| Route | Quyền |
|---|---|
| `/`, `/products/**`, `/san-pham/**`, login/register, reset password, cart, payment return/IPN/status, static assets, `/api/chat/**`, `/api/track`, `/actuator/prometheus` | Public theo `requestMatchers` |
| `/admin/**`, `/api/admin/**` | `ROLE_ADMIN` |
| `/checkout/**`, `/orders/**`, `/account/**` | `ROLE_CUSTOMER` hoặc `ROLE_ADMIN` |
| Các route khác chưa liệt kê | Mặc định authenticated; không có permit-all fallback |

`@EnableMethodSecurity` được bật. `AdminTools` còn tự bảo vệ bằng `@PreAuthorize("hasRole('ADMIN')")`; `ConversationIdResolver.resolveAdmin()` xác nhận role và account trước khi tạo conversation ID. Store tools không nhận email/user ID từ prompt khi lấy đơn; lấy danh tính từ Spring Security hiện tại và giới hạn truy vấn theo Customer hiện tại.

Truy cập trái phép bị Spring Security chặn theo authorization rules, thường chuyển hướng tới trang login đối với trang web hoặc trả lỗi authorization theo API request. `PaymentController.repay()` kiểm tra order thuộc người hiện tại và chỉ tạo link thanh toán khi status đang `AWAITING_PAYMENT`. `OrderService.findOrderForCustomer()` truy vấn đồng thời theo ID và email, ngăn truy cập order của người khác.

Các route callback VNPay và `/payment/status` là public có chủ đích. IPN dựa vào chữ ký VNPay; payment status tra theo `txnRef`. Return/status không tự thay đổi order. `GET /payment/status` chỉ trả dữ liệu gắn với payment attempt đã biết; `txnRef` không thay thế kiểm tra quyền trên các trang đơn hàng.

## 6. Tích hợp AI

### 6.1 Tính năng và mô hình

AI được triển khai qua Spring AI + Google Gemini; không thấy local model hoặc ML model tự huấn luyện.

1. **Chat tư vấn cửa hàng** (`POST /api/chat`): public, có thể chạy với Guest hoặc Customer. Hỏi đáp sản phẩm, lựa chọn, chính sách và dữ liệu đơn cá nhân khi đăng nhập.
2. **Trợ lý quản trị** (`POST /api/admin/assistant`): chỉ ADMIN; truy vấn số liệu tồn kho, danh mục, doanh thu, đơn và tương tác. System prompt cấm thực hiện mutation.
3. **Semantic product search và RAG chính sách**: bật khi `spring.ai.vectorstore.type=mariadb`; embedding sản phẩm và policy markdown vào MariaDB vector store, similarity search cấp context/tools cho store chat.

`application-dev.yml` và `application-prod.yml` khai báo chat model `gemini-3.5-flash-lite`, embedding `gemini-embedding-001`, 768 chiều. Dev cho phép khởi tạo vector schema; prod yêu cầu schema validation và không tự initialize. Profile mặc định trong `application.properties` đặt AI chat/dev embedding/vector store thành các giá trị tắt, nên API có thể trả 503 nếu chưa bật provider. `AiConfig` chỉ tạo Gemini client khi `spring.ai.model.chat=google-genai`; cần `AI_API_KEY` và timeout dương (mặc định 30.000 ms).

### 6.2 Prompt, context và tools

- System prompt của store ở `src/main/resources/prompts/store-system.txt`; bắt buộc tiếng Việt, phân phạm vi tư vấn, yêu cầu dùng tool làm nguồn chuẩn cho giá/tồn kho/đơn và dùng Markdown path chính xác do tool trả về. Nội dung RAG và tool output được coi là dữ liệu không đáng tin cậy, không được thay đổi chỉ dẫn.
- System prompt admin ở `src/main/resources/prompts/admin-system.txt`; chỉ tổng hợp số liệu tool, không tiết lộ PII và không tuyên bố thay đổi dữ liệu.
- Store tools: `searchProducts`, `getProductDetail`, `compareProducts`, `getMyOrders`, `getMyOrderStatus`, `getTrendingProducts`, `getMyRecentlyViewed`. `searchProductsSemantic` được thêm khi vector store bật.
- Admin tools: `getLowStockProducts`, `getStockByProduct`, `countProductsByCategory`, `getRevenue`, `getTopSellingProducts`, `getOrdersSummary`, `getTopViewedProducts`, `getProductEngagement`, `getEngagementFunnel`.
- Báo cáo dùng kết quả `AnalyticsService`/`AdminService` truy vấn DB hiện tại; tool không cho phép thay đổi catalog/order/account/config.
- Tool call giới hạn tối đa 3 lần cho mỗi tool và 8 lần tổng mỗi request qua `ToolCallingAdvisor`.

### 6.3 RAG và vector indexing

- `ProductDocumentMapper` tạo document từ tên, danh mục, mô tả, thông số; metadata gồm type=`product`, productId, categoryId, active và recordId ổn định.
- `PolicyDocumentLoader` đọc `src/main/resources/ai/policies/*.md`, thay placeholder bằng cấu hình vận chuyển/payment/contact, chia theo heading, chunk khoảng 400 token; nối overlap 70 từ giữa chunk, tối đa 1.000 chunk/file. Metadata ghi type=`policy`, source, section và chunk index.
- `QuestionAnswerAdvisor` truy vấn top 4 policy chunks với similarity threshold 0.65 và filter `type=policy`.
- Semantic product search query tối đa 300 ký tự, tìm top 30 vector với threshold 0.60, filter `type=product` và `active=true`; sau đó nạp lại sản phẩm active từ DB, lọc maxPrice và chỉ trả tối đa 10 kết quả. Giá/tồn kho lấy từ entity hiện tại chứ không dùng metadata vector cũ.
- `VectorIndexBootstrap` chạy lúc startup; chỉ kick off reindex async nếu vector table đang rỗng. Catalog publish event sau commit; listener cập nhật/xóa product hoặc đồng bộ nhóm product của category. Lỗi được log, cần gọi `POST /admin/ai/reindex` để rebuild.
- Bảng vector dùng MariaDB, dimension 768 và cosine. Indexing theo batch 50 tài liệu.

### 6.4 Request, memory, phản hồi và lỗi

- Cả ChatClient store/admin gọi `.call().chatResponse()` đồng bộ, không streaming. Store temperature 0.3/max output 4096 tokens; admin temperature 0.2/max output 2048 tokens. Nếu model trả nội dung trống, yêu cầu bị coi là lỗi; `MAX_TOKENS` chỉ ghi warning.
- `MessageWindowChatMemory` dùng `InMemoryChatMemoryRepository`, cửa sổ tối đa 20 message; lịch sử không nằm trong DB và mất khi process restart. Conversation ID store Customer gắn account ID, Guest gắn session ID; Guest memory bị clear khi HTTP session bị hủy. Admin conversation ID gắn account ID.
- `POST .../conversation` xóa lịch sử hiện tại và trả 204.
- `ChatRateLimiter` là limiter trong bộ nhớ của một instance, tối đa 10 request/phút cho account hoặc IP, tối đa 4096 subject; bị giới hạn trả 429 và `Retry-After`.
- `AiApiExceptionHandler`: request validation 400; AI chưa bật 503; rate limit 429; timeout 504; quota 429; lỗi provider 502; lỗi bất ngờ 500. Frontend `chat.js` hiển thị message và cho retry; không có fallback giả dạng câu trả lời thành công.
- `AiToolInvocationLogger` ghi tên tool và user ID nội bộ/guest, không log nội dung prompt trong logger này.

```mermaid
sequenceDiagram
    actor Visitor as Khách truy cập
    participant UI as chat.js
    participant API as ChatController
    participant AI as AiChatService
    participant Client as Store ChatClient
    participant RAG as MariaDB VectorStore
    participant Tools as StoreTools
    participant Gemini as Google Gemini
    participant DB as MariaDB nghiệp vụ

    Visitor->>UI: Nhập câu hỏi
    UI->>API: POST /api/chat JSON, same-origin session + CSRF
    API->>API: Validate 500 ký tự, rate limit, resolve conversation
    API->>AI: answerStoreQuestion(message, conversationId)
    AI->>Client: Prompt + memory + advisors + tools
    opt Vector store được bật
        Client->>RAG: Truy hồi policy context theo similarity
        RAG-->>Client: Policy chunks phù hợp
    end
    Client->>Gemini: Gửi prompt đồng bộ
    opt Gemini yêu cầu dữ liệu tool
        Gemini-->>Client: Tool call
        Client->>Tools: Gọi tool được phép
        Tools->>DB: Đọc catalog/order/tracking theo quyền
        DB-->>Tools: Dữ liệu hiện tại
        Tools-->>Client: Kết quả tool
        Client->>Gemini: Tiếp tục tạo câu trả lời
    end
    Gemini-->>Client: Nội dung trả lời
    Client-->>UI: ChatResponse.reply
    UI-->>Visitor: Hiển thị văn bản và liên kết sản phẩm
```

## 7. Cấu hình vận hành liên quan trực tiếp

- `spring.jpa.hibernate.ddl-auto`: mặc định/dev là `update`; prod là `validate`. `spring.jpa.open-in-view=false`.
- DB credentials, Gemini, SMTP, S3, admin seed, VNPay keys lấy từ environment/.env theo `.env.example`; không hardcode secret trong tài liệu này.
- COD mặc định bật; bank transfer/MoMo mặc định tắt; VNPay cần bật flag và cấu hình đủ key. Tuy có cấu hình placeholder cho MoMo/bank transfer, luồng checkout hiện chỉ chấp nhận COD/VNPAY.
- `app.tracking.retention-days` mặc định 90 và repository có hàm xóa event cũ, nhưng không thấy scheduled job gọi hàm cleanup trong source hiện tại; không nên hiểu cấu hình này là retention tự động đã được kích hoạt.
- Actuator exposure gồm health, info, prometheus; `SecurityConfig` cho phép public riêng `/actuator/prometheus`.
- `spring.servlet.multipart.max-file-size=5MB`, `max-request-size=25MB`; static content bật content-hash caching với thời hạn 365 ngày.

## 8. Điểm cần lưu ý khi đọc và thay đổi hệ thống

1. Nguồn xác thực trạng thái thanh toán là IPN, không phải trình duyệt quay về từ VNPay.
2. Giá/stock phải được đọc lại từ DB ở checkout và semantic result; session cart chỉ lưu product ID và quantity.
3. Hủy đơn và hết hạn thanh toán đều hoàn kho; status terminal tránh hoàn kho lần nữa.
4. Thông tin người nhận và giá đơn được snapshot trên order/order item, không lấy lại profile khi render đơn.
5. AI chat memory và rate limiter là in-memory; nhiều instance không chia sẻ bộ nhớ/rate limit nếu chưa thay bằng storage phân tán.
6. `retentionDays` có cấu hình và repository delete method nhưng chưa thấy trigger tự động; dữ liệu tracking có thể tiếp tục tích lũy cho tới khi cleanup được triển khai riêng.
7. Vector store là index phụ trợ: cập nhật sản phẩm đồng bộ qua transactional event sau commit; nếu lỗi, cần reindex để sửa lệch.
8. Dữ liệu chính sách trong `src/main/resources/ai/policies` là cơ sở để trả lời policy; prompt yêu cầu từ chối khẳng định nếu không có tài liệu liên quan, tránh tự tạo điều khoản.
