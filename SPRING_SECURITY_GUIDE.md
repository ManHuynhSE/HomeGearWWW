# Hướng dẫn Spring Security của HomeGearWWW

## Phạm vi và cách đọc

Tài liệu này mô tả cấu hình và luồng bảo mật có trong mã nguồn hiện tại, tập trung vào Spring Security, tài khoản, session, phân quyền và dữ liệu được giới hạn theo chủ sở hữu. Các đường dẫn source bên dưới tính từ thư mục gốc repository.

## 1. Tổng quan cấu hình Spring Security

### 1.1 Mô hình xác thực

Ứng dụng dùng **stateful HTTP session với form login** của Spring Security:

- Trang đăng nhập: `GET /login`; form gửi `POST /login` với `username` (email) và `password`.
- Spring Security xác thực qua `UserDetailsService` và `PasswordEncoder`.
- Authentication được giữ trong SecurityContext/session theo cơ chế mặc định của Spring Security.
- Không có JWT, Basic Auth, OAuth2 login, refresh token hay cơ chế xác thực bearer token trong code hiện tại.
- `UserAccount` trong database lưu thông tin tài khoản; password được encode bằng BCrypt.

### 1.2 Các thành phần cấu hình và thuộc tính

| Thành phần | Vai trò trong hệ thống |
|---|---|
| [`SecurityConfig.java`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) — `@Configuration`, `@EnableMethodSecurity` | Khai báo `SecurityFilterChain`, `PasswordEncoder`, form login, URL authorization và logout. Không có `@EnableWebSecurity` tường minh. |
| [`AccountUserDetailsService.java`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java) — `UserDetailsService` | Tìm `UserAccount` theo email không phân biệt hoa thường, tạo `UserDetails` và authority `ROLE_...`. |
| [`UserAccount.java`](src/main/java/iuh/fit/demoprj/model/entity/UserAccount.java), [`Role.java`](src/main/java/iuh/fit/demoprj/model/enums/Role.java) | Entity tài khoản và enum role được dùng để xác thực/phân quyền. |
| [`AccountService.java`](src/main/java/iuh/fit/demoprj/service/AccountService.java) | Đăng ký, cập nhật hồ sơ, đổi mật khẩu và thao tác địa chỉ của tài khoản hiện tại. |
| [`PasswordResetService.java`](src/main/java/iuh/fit/demoprj/service/PasswordResetService.java) | Tạo và kiểm tra reset token, đặt mật khẩu mới. |
| [`DataInitializer.java`](src/main/java/iuh/fit/demoprj/config/DataInitializer.java) | Tạo admin ban đầu theo cấu hình opt-in; password seed cũng được BCrypt encode. |

Các thuộc tính liên quan trực tiếp:

| Thuộc tính | Nơi cấu hình | Ý nghĩa |
|---|---|---|
| `homegear.admin.seed-email=${ADMIN_SEED_EMAIL:}` | `src/main/resources/application.properties` | Email admin seed tùy chọn. |
| `homegear.admin.seed-password=${ADMIN_SEED_PASSWORD:}` | `src/main/resources/application.properties` | Password admin seed tùy chọn; `DataInitializer` yêu cầu tối thiểu 12 ký tự. |
| `homegear.password-reset.token-valid-minutes=30` | `src/main/resources/application.properties` | Thời hạn reset token; `PasswordResetService` có fallback 30 phút. |

Không thấy cấu hình `server.servlet.session.timeout`, `SessionCreationPolicy`, `AuthenticationProvider`, `AuthenticationManager`, CORS hay custom security filter trong các file cấu hình của ứng dụng. `application-dev.yml` và `application-prod.yml` không khai báo các thiết lập Spring Security bổ sung.

### 1.3 Filter chain, session, CORS và CSRF

- `SecurityConfig.securityFilterChain(...)` gọi `http.userDetailsService(...)` và khai báo authorization, `formLogin` và `logout`.
- Không gọi `sessionManagement(...)` hoặc đặt `SessionCreationPolicy.STATELESS`; ứng dụng **không cấu hình stateless**. Với cấu hình mặc định, form login dùng session và Spring Security lưu SecurityContext theo cơ chế session.
- Không có timeout session riêng trong cấu hình ứng dụng. Với embedded servlet container và cấu hình mặc định Spring Boot, thời gian inactivity mặc định là 30 phút; request tiếp tục sử dụng session sẽ làm mới thời điểm hoạt động. Môi trường triển khai có thể ghi đè giá trị này.
- `HttpSession` được tạo khi request đầu tiên cần session, ví dụ trang chi tiết sản phẩm lấy session ID để tracking, endpoint chat khách dùng session, hoặc các luồng giỏ hàng/đăng nhập.
- Không có `CorsConfigurationSource`, `WebMvcConfigurer#addCorsMappings` hay `.cors(...)` trong cấu hình được tìm thấy. Ứng dụng không khai báo allow-list cross-origin trong Spring Security.
- CSRF **không bị tắt**: `SecurityConfig` không gọi `.csrf(csrf -> csrf.disable())`. Các form Thymeleaf POST/DELETE gửi `_csrf` token; ví dụ [`login.html`](src/main/resources/templates/login.html), [`account-profile.html`](src/main/resources/templates/account-profile.html), [`cart.html`](src/main/resources/templates/cart.html). JavaScript đọc CSRF meta tags trong [`fragments.html`](src/main/resources/templates/fragments.html).
- Không có custom `OncePerRequestFilter`, JWT filter, `AuthenticationEntryPoint` hoặc `AccessDeniedHandler`.

### 1.4 Chính sách URL

Các matchers được khai báo theo thứ tự trong `SecurityConfig`:

| Chính sách | Pattern |
|---|---|
| `permitAll()` | `/`, `/products`, `/products/**`, `/san-pham/**`, `/login`, `/register`, `/forgot-password`, `/forgot-password/**`, `/reset-password`, `/reset-password/**`, `/cart`, `/cart/**`, `/payment/return`, `/payment/ipn/**`, `/payment/status`, `/actuator/prometheus`, `/css/**`, `/js/**`, `/images/**`, `/favicon.ico`, `/error`, `/api/chat/**`, `/api/track` |
| `hasRole("ADMIN")` | `/api/admin/**`, `/admin/**` |
| `hasAnyRole("CUSTOMER", "ADMIN")` | `/checkout`, `/checkout/**`, `/orders`, `/orders/**`, `/account`, `/account/**` |
| `authenticated()` | Mọi request còn lại (`.anyRequest().authenticated()`) |

`hasRole("ADMIN")` được Spring Security đối chiếu với authority `ROLE_ADMIN`. Không có permit-all fallback cho các route chưa liệt kê.

### 1.5 Sơ đồ kiến trúc

```mermaid
flowchart LR
    C[Browser / Client] -->|HTTP + JSESSIONID cookie| F[Spring Security FilterChainProxy]
    F --> SC[SecurityFilterChain]
    SC --> CSRF[CsrfFilter - framework default]
    SC --> LOGIN[Form login filters - framework default]
    SC --> AUTHZ[AuthorizationFilter / URL rules]
    LOGIN --> AM[AuthenticationManager - framework configured]
    AM --> UDS[AccountUserDetailsService]
    UDS --> UAR[UserAccountRepository]
    UAR --> DB[(MariaDB: user_accounts)]
    AM --> PE[BCryptPasswordEncoder]
    AUTHZ --> MC[Method security: @EnableMethodSecurity]
    SC --> CTX[SecurityContext / HTTP session]
    CTX --> C
    AUTHZ --> CTRL[Controllers and services]
    CTRL --> DB
    CTRL --> CHAT[Chat and business services]
```

Sơ đồ thể hiện các thành phần Spring Security được cấu hình hoặc sử dụng. `AuthenticationManager` và filter đăng nhập là thành phần framework; project không tự khai báo implementation/bean riêng.

## 2. Danh sách file, class và thành phần bảo mật

| Nhóm | Thành phần thực tế | Vai trò / ghi chú |
|---|---|---|
| Cấu hình | [`SecurityConfig`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) | Cấu hình duy nhất có `SecurityFilterChain`; bật method security và khai báo form login/logout. |
| Password encoding | [`SecurityConfig.passwordEncoder()`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) | Trả về `BCryptPasswordEncoder`. Được dùng trong đăng ký, đổi/reset password và seed admin. |
| Authentication success | [`SecurityConfig.authenticationSuccessHandler()`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) | Redirect tài khoản có `ROLE_ADMIN` đến `/admin`, các tài khoản khác đến `/products`. |
| User lookup | [`AccountUserDetailsService.loadUserByUsername(String)`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java) | Truy vấn [`UserAccountRepository`](src/main/java/iuh/fit/demoprj/repository/UserAccountRepository.java) qua `findByEmailIgnoreCase`; tạo `UserDetails` với username là email và authority role. |
| Repository | [`UserAccountRepository`](src/main/java/iuh/fit/demoprj/repository/UserAccountRepository.java) | Truy vấn tài khoản theo email; entity lưu ở bảng `user_accounts`. |
| Role mapping | [`Role`](src/main/java/iuh/fit/demoprj/model/enums/Role.java) và [`AccountUserDetailsService`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java) | Enum chỉ có `CUSTOMER`, `ADMIN`; map thành `ROLE_CUSTOMER`, `ROLE_ADMIN` bằng `SimpleGrantedAuthority`. |
| Entity tài khoản | [`UserAccount`](src/main/java/iuh/fit/demoprj/model/entity/UserAccount.java) | Lưu email, BCrypt password, role và thông tin hồ sơ. Không có cờ enabled/locked/expired trong entity. |
| Account flows | [`AccountController`](src/main/java/iuh/fit/demoprj/controller/AccountController.java), [`AccountService`](src/main/java/iuh/fit/demoprj/service/AccountService.java) | Đăng ký, xem/sửa hồ sơ, đổi password, CRUD địa chỉ. Dùng email từ `Authentication` để xác định chủ thể. |
| Password reset | [`PasswordResetController`](src/main/java/iuh/fit/demoprj/controller/PasswordResetController.java), [`PasswordResetService`](src/main/java/iuh/fit/demoprj/service/PasswordResetService.java) | Flow reset qua email với token một lần; token nằm trong `password_reset_tokens`. |
| Session/chat | [`ChatController`](src/main/java/iuh/fit/demoprj/ai/web/ChatController.java), [`ConversationIdResolver`](src/main/java/iuh/fit/demoprj/ai/web/ConversationIdResolver.java), [`ChatMemoryConfiguration`](src/main/java/iuh/fit/demoprj/ai/config/ChatMemoryConfiguration.java) | Store chat guest dùng session ID; customer/admin chat dùng account ID. Guest chat memory được xóa khi `HttpSession` bị hủy. |
| Method security | [`AdminTools`](src/main/java/iuh/fit/demoprj/ai/tools/AdminTools.java) | `@PreAuthorize("hasRole('ADMIN')")` trên class; defense-in-depth ngoài URL rules. |
| Authentication filters | Không có custom filter | Không tìm thấy class kế thừa `OncePerRequestFilter` hoặc JWT filter. Form-login filters do Spring Security cung cấp. |
| Provider/manager | Không khai báo bean riêng | Không có class `AuthenticationProvider`/`AuthenticationManager` tùy chỉnh. `SecurityConfig` cung cấp `UserDetailsService` và `PasswordEncoder` cho cơ chế form login chuẩn. |
| 401/403 handling | Không có custom handler | Không tìm thấy `AuthenticationEntryPoint` hoặc `AccessDeniedHandler`. Spring Security xử lý theo mặc định. `AiApiExceptionHandler` chỉ xử lý lỗi thuộc API AI, không phải security entry point. |
| CORS | Không có cấu hình riêng | Không tìm thấy CORS allow-list trong Security config hoặc MVC config. |
| Token | Chỉ có password reset token | Không có access JWT, refresh token hoặc token blacklist. |
| Database session/audit | Không có entity/bảng tương ứng | Session và SecurityContext không được lưu qua entity/JPA. Không thấy bảng audit bảo mật. |

## 3. Luồng xử lý End-to-End

### 3.1 Luồng 1 — Đăng nhập và cấp phát thông tin xác thực

1. Người dùng mở `GET /login`; [`HomeController.login()`](src/main/java/iuh/fit/demoprj/controller/HomeController.java) trả template `login`.
2. [`login.html`](src/main/resources/templates/login.html) gửi `POST /login` với field `username` (được nhập là email), `password` và CSRF token.
3. Request được form-login filter của Spring Security xử lý trước controller. Đây không phải handler đăng nhập tự viết trong `AccountController`.
4. Cơ chế xác thực gọi [`AccountUserDetailsService.loadUserByUsername(username)`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java).
5. [`UserAccountRepository`](src/main/java/iuh/fit/demoprj/repository/UserAccountRepository.java) qua `findByEmailIgnoreCase(username)` đọc [`UserAccount`](src/main/java/iuh/fit/demoprj/model/entity/UserAccount.java) từ `user_accounts`. Nếu không có tài khoản, service ném `UsernameNotFoundException`.
6. [`AccountUserDetailsService`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java) trả `UserDetails` có password đã lưu và `SimpleGrantedAuthority("ROLE_" + account.getRole().name())`.
7. Spring Security kiểm tra password với bean `BCryptPasswordEncoder`.
8. Khi thành công, framework đặt `Authentication` vào `SecurityContext` và lưu theo cơ chế HTTP session mặc định. `AuthenticationSuccessHandler` trong [`SecurityConfig`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) redirect ADMIN tới `/admin`, role khác tới `/products`.
9. Browser tiếp tục gửi session cookie cho các request sau. Không có JWT được phát hành.

```mermaid
sequenceDiagram
    actor User
    participant Browser
    participant Filter as Spring Security form-login filter
    participant AM as AuthenticationManager
    participant UDS as AccountUserDetailsService
    participant Repo as UserAccountRepository
    participant DB as user_accounts
    participant Encoder as BCryptPasswordEncoder
    participant Handler as AuthenticationSuccessHandler

    User->>Browser: Nhập email và password
    Browser->>Filter: POST /login + username/password + CSRF
    Filter->>AM: Authentication request
    AM->>UDS: loadUserByUsername(username)
    UDS->>Repo: findByEmailIgnoreCase(username)
    Repo->>DB: SELECT UserAccount
    DB-->>Repo: Email, encoded password, role
    Repo-->>UDS: UserAccount
    UDS-->>AM: UserDetails + ROLE_*
    AM->>Encoder: matches(rawPassword, encodedPassword)
    Encoder-->>AM: Password valid
    AM-->>Filter: Authenticated Authentication
    Filter->>Filter: Save SecurityContext in HTTP session
    Filter->>Handler: Authentication success
    Handler-->>Browser: Redirect /admin or /products + session cookie
```

`AuthenticationManager`/filter là framework components, không có implementation riêng trong source. Provider implementation không được project khai báo tường minh.

### 3.2 Luồng 2 — Request có session đi qua Filter Chain

1. Browser gửi request và session cookie nếu đã có.
2. Servlet container khôi phục `HttpSession`; Spring Security nạp SecurityContext theo cơ chế mặc định.
3. Request đi qua `FilterChainProxy` và `SecurityFilterChain`; POST/PUT/PATCH/DELETE chịu CSRF validation mặc định.
4. `AuthorizationFilter` áp dụng matcher URL trong [`SecurityConfig`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java). Nếu request khớp vùng protected, Authentication/authority được kiểm tra.
5. Nếu URL được phép, controller/service chạy. Ví dụ [`OrderController`](src/main/java/iuh/fit/demoprj/controller/OrderController.java) truyền `authentication.getName()` sang [`OrderService.findOrderForCustomer(...)`](src/main/java/iuh/fit/demoprj/service/OrderService.java), nơi truy vấn order theo cả ID và email chủ đơn.
6. Nếu anonymous truy cập URL cần login, xử lý form-login mặc định điều hướng đến login. Nếu đã xác thực nhưng thiếu role, xử lý mặc định trả access denied (thường là HTTP 403). Không có handler API 401/403 tùy chỉnh trong code.

```mermaid
sequenceDiagram
    actor User
    participant Browser
    participant Container as Servlet container
    participant Proxy as FilterChainProxy
    participant Chain as SecurityFilterChain
    participant Context as SecurityContext / HttpSession
    participant Authz as URL and method authorization
    participant Controller
    participant Service
    participant DB

    User->>Browser: Request protected resource
    Browser->>Container: HTTP request + JSESSIONID
    Container->>Proxy: Dispatch request
    Proxy->>Chain: Apply configured filters
    Chain->>Context: Load Authentication from session
    Context-->>Chain: Authentication + GrantedAuthority
    Chain->>Authz: Check URL matcher and required role
    alt Authorized
        Authz->>Controller: Continue request
        Controller->>Service: Call with authenticated principal
        Service->>DB: Query scoped by principal/owner where applicable
        DB-->>Service: Resource
        Service-->>Controller: Result
        Controller-->>Browser: HTTP response
    else Anonymous or insufficient authority
        Authz-->>Browser: Default login redirect or access denied
    end
```

### 3.3 Luồng 3 — Kiểm tra phân quyền

- **URL level:** thực hiện trong [`SecurityConfig.securityFilterChain(...)`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java) qua `permitAll()`, `hasRole(...)`, `hasAnyRole(...)` và `.anyRequest().authenticated()`.
- **Method level:** `@EnableMethodSecurity` được bật trên [`SecurityConfig`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java); [`AdminTools`](src/main/java/iuh/fit/demoprj/ai/tools/AdminTools.java) có class-level `@PreAuthorize("hasRole('ADMIN')")`. Không tìm thấy `@Secured` hoặc `@RolesAllowed`.
- **Role mapping:** `Role.ADMIN` → `ROLE_ADMIN`; `Role.CUSTOMER` → `ROLE_CUSTOMER`. `hasRole("ADMIN")` tương ứng authority có prefix `ROLE_`.
- **Khi bị từ chối:** không có `AuthenticationEntryPoint`/`AccessDeniedHandler` tùy chỉnh. Các endpoint MVC thường nhận redirect login khi chưa xác thực; authenticated nhưng sai role bị access denied theo default handler. Endpoint API không có JSON security-error contract riêng.

### 3.4 Các luồng phụ

| Luồng | Cách triển khai |
|---|---|
| Đăng ký | [`AccountController.register()`](src/main/java/iuh/fit/demoprj/controller/AccountController.java) kiểm tra trường bắt buộc và password tối thiểu 8 ký tự; [`AccountService.register()`](src/main/java/iuh/fit/demoprj/service/AccountService.java) chuẩn hóa email, kiểm tra trùng email và lưu password đã BCrypt encode với role `CUSTOMER`. |
| Đăng xuất | Spring Security xử lý logout qua `/logout`, redirect `/products?logout`. Template gửi POST kèm CSRF token. Không có logout controller riêng hay token blacklist. |
| Đổi password | [`AccountController.changePassword()`](src/main/java/iuh/fit/demoprj/controller/AccountController.java) gọi [`AccountService.changePassword()`](src/main/java/iuh/fit/demoprj/service/AccountService.java); kiểm tra current password bằng `PasswordEncoder.matches`, password mới tối thiểu 8 ký tự, confirm khớp và khác password cũ. |
| Quên/reset password | [`PasswordResetController`](src/main/java/iuh/fit/demoprj/controller/PasswordResetController.java) gọi [`PasswordResetService`](src/main/java/iuh/fit/demoprj/service/PasswordResetService.java). Email không tồn tại được xử lý im lặng để tránh account enumeration; token UUID được lưu và hết hạn theo `homegear.password-reset.token-valid-minutes` (30 phút mặc định). Khi reset thành công, password được encode và tất cả reset token của tài khoản bị xóa. |
| Store AI chat | `/api/chat/**` công khai ở URL level; [`ChatController`](src/main/java/iuh/fit/demoprj/ai/web/ChatController.java) dùng session ID cho guest, account ID cho customer qua [`ConversationIdResolver`](src/main/java/iuh/fit/demoprj/ai/web/ConversationIdResolver.java). Guest memory được dọn khi session bị hủy. |
| Admin AI | `/api/admin/**` yêu cầu ADMIN ở URL level; [`ConversationIdResolver.resolveAdmin()`](src/main/java/iuh/fit/demoprj/ai/web/ConversationIdResolver.java) còn xác minh role/tài khoản và [`AdminTools`](src/main/java/iuh/fit/demoprj/ai/tools/AdminTools.java) yêu cầu `hasRole('ADMIN')`. |
| Refresh token / JWT revocation / OAuth2 callback | Không có trong code hiện tại. |

## 4. Bảng/Entity và quan hệ dữ liệu liên quan bảo mật

Không có bảng riêng cho `roles`, `permissions`, `user_roles`, `role_permissions`, session HTTP, access token, refresh token hay security audit. Role là enum trong `user_accounts`.

| Entity / bảng | Trường quan trọng | Ràng buộc / ý nghĩa bảo mật |
|---|---|---|
| [`UserAccount`](src/main/java/iuh/fit/demoprj/model/entity/UserAccount.java) / `user_accounts` | `id: Long`; `fullName: String`; `email: String`; `password: String`; `role: Role`; `phone: String`; `address: String` | `fullName`, `email`, `password`, `role` là `nullable=false`; email `unique=true`; `role` lưu `EnumType.STRING`, mặc định `CUSTOMER`. `password` chứa giá trị BCrypt do service encode. Không có `enabled`, `locked`, `accountExpired` hay trạng thái xác minh email trong entity. |
| [`PasswordResetToken`](src/main/java/iuh/fit/demoprj/model/entity/PasswordResetToken.java) / `password_reset_tokens` | `id: Long`; `token: String`; `account: UserAccount`; `expiresAt: Instant`; `createdAt: Instant`; `usedAt: Instant` | Token `nullable=false`, `unique=true`, dài tối đa 64; account là `ManyToOne(optional=false)` qua `account_id`; expiry/createdAt bắt buộc. `isUsable()` yêu cầu chưa dùng và chưa hết hạn. Flow hiện tại thu hồi bằng delete; không set `usedAt`. |
| [`CustomerAddress`](src/main/java/iuh/fit/demoprj/model/entity/CustomerAddress.java) / `customer_addresses` | `id`; `customer: UserAccount`; `recipientName`; `phone`; `addressDetail`; `isDefault`; `createdAt` | `customer_id` là `ManyToOne(optional=false)`, not null. Trường nội dung bắt buộc; độ dài name 120, phone 32, address 500. Service truy vấn/sửa/xóa theo đồng thời address ID và customer ID. |
| [`CustomerOrder`](src/main/java/iuh/fit/demoprj/model/entity/CustomerOrder.java) / `customer_orders` | `id`; `customer: UserAccount`; `createdAt`; `total`; thông tin giao hàng; `checkoutToken`; `status`; `paymentStatus` | `customer` là `ManyToOne(optional=false)`; checkout token unique (36); order truy vấn cho customer theo owner. Đây là dữ liệu nghiệp vụ được giới hạn theo principal, không phải credential. |
| [`ProductEvent`](src/main/java/iuh/fit/demoprj/tracking/model/ProductEvent.java) / `product_events` | `productId`; `eventType`; `userId`; `sessionHash`; `source`; `createdAt` | `userId` nullable; `sessionHash` bắt buộc, dài 64. `userId`/`productId` là scalar, không khai báo quan hệ JPA/FK theo entity và tài liệu dự án. Đây là tracking identity dạng hash, không phải session/authentication store. |

Không tìm thấy entity `HttpSession` hoặc cấu hình Spring Session JDBC/Redis; session runtime và SecurityContext không được ánh xạ thành các bảng JPA trên.

```mermaid
erDiagram
    USER_ACCOUNTS {
        BIGINT id PK
        VARCHAR full_name
        VARCHAR email UK
        VARCHAR password
        VARCHAR role
        VARCHAR phone
        VARCHAR address
    }
    PASSWORD_RESET_TOKENS {
        BIGINT id PK
        VARCHAR token UK
        BIGINT account_id FK
        TIMESTAMP expires_at
        TIMESTAMP created_at
        TIMESTAMP used_at
    }
    CUSTOMER_ADDRESSES {
        BIGINT id PK
        BIGINT customer_id FK
        VARCHAR recipient_name
        VARCHAR phone
        VARCHAR address_detail
        BOOLEAN is_default
        TIMESTAMP created_at
    }
    CUSTOMER_ORDERS {
        BIGINT id PK
        BIGINT customer_id FK
        TIMESTAMP created_at
        DECIMAL total
        VARCHAR checkout_token UK
        VARCHAR status
        VARCHAR payment_status
    }
    PRODUCT_EVENTS {
        BIGINT id PK
        BIGINT product_id
        BIGINT user_id
        CHAR session_hash
        VARCHAR event_type
        TIMESTAMP created_at
    }
    USER_ACCOUNTS ||--o{ PASSWORD_RESET_TOKENS : "account_id"
    USER_ACCOUNTS ||--o{ CUSTOMER_ADDRESSES : "customer_id"
    USER_ACCOUNTS ||--o{ CUSTOMER_ORDERS : "customer_id"
```

`PRODUCT_EVENTS.user_id` trong sơ đồ chỉ là scalar nullable, không biểu diễn quan hệ FK. Session runtime cũng không xuất hiện trong ERD vì không có entity/bảng tương ứng.

## 5. Ma trận vai trò và quyền hạn

### 5.1 Role / endpoint

| Principal / authority | Nhóm chức năng hoặc endpoint | Cách kiểm tra |
|---|---|---|
| Guest / anonymous | Storefront, product pages, login/register, forgot/reset password, cart, payment callback/status, static assets, `/api/chat/**`, `/api/track`, `/actuator/prometheus` | Danh sách `permitAll()` trong `SecurityConfig`. Các thao tác ghi vẫn chịu CSRF mặc định nếu là request unsafe. |
| `ROLE_CUSTOMER` | `/checkout/**`, `/orders/**`, `/account/**`; Store chat gắn conversation với account; customer-specific store tools | `hasAnyRole("CUSTOMER", "ADMIN")`; role được tạo từ `UserAccount.role`; service dùng email principal để giới hạn dữ liệu. |
| `ROLE_ADMIN` | `/admin/**`, `/api/admin/**`; cũng được phép vào checkout/orders/account URL group theo `hasAnyRole` | `hasRole("ADMIN")` trên URL; `AdminTools` có thêm `@PreAuthorize("hasRole('ADMIN')")`. |
| User đã xác thực với role khác (không có enum này hiện tại) | Các route không được liệt kê cụ thể | `.anyRequest().authenticated()` chỉ yêu cầu authenticated; role-specific rules vẫn giới hạn các vùng ADMIN/CUSTOMER. |

Role/authority hiện có trong [`Role.java`](src/main/java/iuh/fit/demoprj/model/enums/Role.java) chỉ gồm `CUSTOMER` và `ADMIN`; không có permission granular, scope hay role hierarchy.

### 5.2 Ràng buộc theo chủ sở hữu và điểm cần lưu ý

- **Đơn hàng:** [`OrderController`](src/main/java/iuh/fit/demoprj/controller/OrderController.java) lấy email từ `Authentication`; [`OrderService.findOrderForCustomer(id, email)`](src/main/java/iuh/fit/demoprj/service/OrderService.java) truy vấn theo cả order ID và email chủ sở hữu. Danh sách đơn cũng lấy customer theo email principal.
- **Địa chỉ:** [`AccountService`](src/main/java/iuh/fit/demoprj/service/AccountService.java) qua `updateAddress`, `deleteAddress` và `setDefaultAddress` tìm địa chỉ theo cả `addressId` và `customerId` của email đã xác thực; không tin customer ID từ request.
- **Store AI tools:** [`StoreTools.currentCustomerEmail()`](src/main/java/iuh/fit/demoprj/ai/tools/StoreTools.java) lấy identity từ `SecurityContextHolder`, yêu cầu authority `ROLE_CUSTOMER`, và không nhận email tùy ý từ nội dung prompt để truy vấn dữ liệu customer.
- **Admin endpoints:** URL `/admin/**` và `/api/admin/**` được bảo vệ ở filter chain; admin AI còn có check ở method/service boundary như mô tả phía trên.
- **Reset token:** `PasswordResetService` xóa reset tokens cũ khi tạo token mới và xóa toàn bộ token sau reset thành công; expiry được kiểm tra ở `PasswordResetToken.isUsable()`.
- **Trạng thái tài khoản:** [`UserAccount`](src/main/java/iuh/fit/demoprj/model/entity/UserAccount.java) không có cờ disabled/locked/expired; [`AccountUserDetailsService`](src/main/java/iuh/fit/demoprj/service/AccountUserDetailsService.java) không ánh xạ trạng thái khóa hoặc yêu cầu xác minh email. Mọi record hợp lệ với email/password/role hiện có thể được nạp thành `UserDetails`.
- **Session policy:** không cấu hình giới hạn số session đồng thời, timeout riêng hoặc `SessionCreationPolicy`; đây là mặc định framework/container, không phải policy riêng trong project.
- **CORS / API errors:** không có CORS allow-list và custom JSON handler cho Spring Security 401/403. Client API có thể cần xử lý redirect login/default access-denied thay vì một JSON contract.
- **Credential/token flows:** không có JWT/refresh token. Reset token là loại token duy nhất được lưu trong bảng, không phải access credential dùng cho request API.
- **Theo dõi bảo mật:** không có bảng audit security riêng; `product_events` là analytics/tracking, không phải log xác thực.

### 5.3 Kết quả rà soát bảo mật

| Mức độ | Trạng thái | Evidence trong code | Nhận định |
|---|---|---|---|
| MEDIUM | Finding đã xác nhận | [`AccountService.changePassword(...)`](src/main/java/iuh/fit/demoprj/service/AccountService.java) chỉ cập nhật password; [`PasswordResetService.resetPassword(...)`](src/main/java/iuh/fit/demoprj/service/PasswordResetService.java) cũng không thu hồi phiên đăng nhập; `SecurityConfig` không khai báo session registry/revocation. | Session đã xác thực trước đó vẫn có thể tiếp tục được dùng sau khi password bị đổi/đặt lại. Nếu session đã bị chiếm quyền, password reset không chấm dứt session đó. |
| Hardening | Chưa xác nhận là lỗ hổng | [`PasswordResetService.resetPassword(...)`](src/main/java/iuh/fit/demoprj/service/PasswordResetService.java) kiểm tra `isUsable()` rồi xóa token; entity [`PasswordResetToken`](src/main/java/iuh/fit/demoprj/model/entity/PasswordResetToken.java) có `usedAt` nhưng flow không set giá trị này. | Hai request reset đồng thời có thể cùng vượt qua kiểm tra trước khi token bị xóa. Có thể làm semantics single-use chắc chắn hơn bằng xử lý atomic/locking. |
| Hardening / tích hợp | Cần xác minh với VNPay thực tế | `/payment/ipn/**` là `permitAll()` trong [`SecurityConfig`](src/main/java/iuh/fit/demoprj/config/SecurityConfig.java), nhưng CSRF không có exclusion riêng. | POST IPN từ server-to-server có thể bị CSRF filter từ chối trước khi xử lý chữ ký. Nếu đây là endpoint IPN đang dùng, cần xác minh và chỉ loại trừ chính xác callback path; vẫn phải giữ kiểm tra chữ ký nhà cung cấp. |
| Hardening | Chưa xác nhận là lỗ hổng | Không thấy cấu hình cookie session trong `application.properties` hoặc `SecurityConfig`. | `Secure`, `HttpOnly`, `SameSite` phụ thuộc default và môi trường triển khai; nên cấu hình phù hợp với TLS termination và origin production. |
| Ghi nhận | Không phải finding | Không thấy `CorsConfigurationSource`, `CorsFilter` hoặc `@CrossOrigin` trong cấu hình bảo mật liên quan. | Không có dấu hiệu project đang mở rộng CORS bằng allow-list rộng; không ghi nhận đây là lỗ hổng. |

Các gạch đầu dòng trên mô tả hành vi được thấy trong code; môi trường reverse proxy, servlet container hoặc cấu hình ngoài repository có thể bổ sung chính sách khác.
