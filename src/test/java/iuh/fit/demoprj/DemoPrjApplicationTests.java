package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.ProductSpecification;
import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.repository.CategoryRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import java.math.BigDecimal;
import java.net.URI;
import java.net.CookieManager;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoPrjApplicationTests {

    @LocalServerPort
    private int port;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    private Product suggestionProduct;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private CustomerOrderRepository orderRepository;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /**
     * productCatalogRenders cần ít nhất 1 sản phẩm khớp từ khóa "Hu" để gợi ý
     * trả về URL. Test tự tạo rồi dọn sau mỗi test — DB trống trên CI không có
     * sản phẩm nào nên assertion gợi ý rớt. Class này gọi HTTP thật (không
     * @Transactional) nên dữ liệu được commit và server nhìn thấy ngay.
     */
    @BeforeEach
    void setUpSuggestionProduct() {
        Category category = categoryRepository.findAll().stream().findFirst()
                .orElseGet(() -> categoryRepository.save(new Category("Thiết bị kiểm thử")));
        Product product = new Product("Máy hút bụi kiểm thử",
                new BigDecimal("1290000"), 10, "Sản phẩm tạo cho test gợi ý.", category);
        product.setSpecifications(List.of(
                new ProductSpecification("cong-suat", "Công suất", "1200", "W", 0)));
        suggestionProduct = productRepository.save(product);
    }

    @AfterEach
    void cleanUpSuggestionProduct() {
        if (suggestionProduct != null && suggestionProduct.getId() != null) {
            productRepository.deleteById(suggestionProduct.getId());
            suggestionProduct = null;
        }
    }

    @Test
    void contextLoads() {
    }

    @Test
    void homeIsSeparateFromFilteredProductCatalog() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/"))
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Danh mục sản phẩm"));
        assertTrue(!response.body().contains("Lọc sản phẩm"));
        assertTrue(!response.body().contains("catalog-filter"));
    }

    @Test
    void cartBadgeHiddenWhenCartIsEmpty() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(!response.body().contains("store-cart-count"));
    }

    @Test
    void productDetailNotFoundReturns404() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        for (String path : new String[] {"/products/999999", "/san-pham/khong-ton-tai-999999"}) {
            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Accept", "text/html").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode(), path);
            assertTrue(response.body().contains("Không tìm thấy trang"), path);
        }
    }


    @Test
    void customerOrderDetailRendersWithLineSubtotalAndCancelModal() throws Exception {
        // Hoi quy cho loi EL1033E o order-detail.html:134 — SpEL khong phan
        // giai duoc T(BigDecimal).valueOf(Integer) nen trang chi tiet don hang
        // vo 500 voi moi don co san pham, modal huy don khong toi duoc trinh
        // duyet va nut "Huy don hang" bam khong co tac dung.
        String email = "order-detail-" + UUID.randomUUID() + "@example.com";
        accountRepository.save(new UserAccount(
                "Khach kiem thu", email, passwordEncoder.encode("Test@1234"), Role.CUSTOMER));
        CustomerOrder order = null;
        try {
            order = orderService.checkout(email, Map.of(suggestionProduct.getId(), 2),
                    "Nguoi nhan kiem thu", "0912345678", "1 Duong Kiem Thu",
                    BigDecimal.valueOf(500_000), BigDecimal.valueOf(30_000),
                    "od-" + UUID.randomUUID().toString().replace("-", ""));
            assertEquals("NEW", order.getStatus());

            HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(new CookieManager())
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpResponse<String> loginPage = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login"))
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, loginPage.statusCode());
            Matcher csrf = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"")
                    .matcher(loginPage.body());
            assertTrue(csrf.find(), "login page should render a CSRF token");
            String form = "username=" + URLEncoder.encode(email, StandardCharsets.UTF_8)
                    + "&password=" + URLEncoder.encode("Test@1234", StandardCharsets.UTF_8)
                    + "&_csrf=" + URLEncoder.encode(csrf.group(1), StandardCharsets.UTF_8);
            HttpResponse<String> loggedIn = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString(form)).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals("/products", loggedIn.uri().getPath(), "login should redirect to /products");

            HttpResponse<String> detail = client.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/orders/" + order.getId()))
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, detail.statusCode(), "order detail page should render");
            assertTrue(detail.body().contains("cancelOrderModal"), "cancel modal should render");
            assertTrue(detail.body().contains("Hủy đơn hàng"), "cancel button should render");
            assertTrue(detail.body().contains("2.580.000"), "line subtotal 2 x 1.290.000 should render");
        } finally {
            if (order != null && order.getId() != null) {
                orderRepository.deleteById(order.getId());
            }
            accountRepository.findByEmailIgnoreCase(email).ifPresent(accountRepository::delete);
        }
    }

    @Test
    void cartIsPublicButCheckoutRequiresAnAccount() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpResponse<String> cartResponse = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/cart")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, cartResponse.statusCode());
        assertTrue(cartResponse.body().contains("Giỏ hàng đang trống"));

        HttpResponse<String> checkoutResponse = client.send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/checkout")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(302, checkoutResponse.statusCode());
        assertTrue(checkoutResponse.headers().firstValue("Location").orElse("").contains("/login"));
    }

    @Test
    void adminRequiresLoginForAnonymousUsers() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/admin")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(302, response.statusCode());
        assertTrue(response.headers().firstValue("Location").orElse("").contains("/login"));
    }

    @Test
    void catalogFiltersSortAndPaginationRender() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        for (String path : new String[] {
                "/products?minPrice=0&maxPrice=100000000&inStockOnly=true&sort=priceAsc",
                "/products?keyword=missing-product&sort=bestSelling",
                "/products?page=1&sort=newest",
                "/products?minPrice=500&maxPrice=100&sort=priceAsc"
        }) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), path);
            assertTrue(response.body().contains("Lọc sản phẩm"), path);
        }
    }

    @Test
    void productCatalogRenders() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/products"))
                .GET()
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("HomeGear"));
        assertTrue(response.body().contains("Miễn phí vận chuyển"));
        assertTrue(response.body().contains("store-search-input"));
        assertTrue(response.body().contains("Lọc sản phẩm"));

        Matcher productLink = Pattern.compile("href=\"(/san-pham/[a-z0-9-]+)\"").matcher(response.body());
        if (productLink.find()) {
            HttpRequest detailRequest = HttpRequest.newBuilder(URI.create(
                    "http://localhost:" + port + productLink.group(1)))
                    .GET()
                    .build();
            HttpResponse<String> detailResponse = HttpClient.newHttpClient()
                    .send(detailRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, detailResponse.statusCode());
            assertTrue(detailResponse.body().contains("Mã sản phẩm: HG-"));
            assertTrue(detailResponse.body().contains("Thông số kỹ thuật"));
            assertTrue(detailResponse.body().contains("Chưa có đánh giá"));
            assertTrue(detailResponse.body().contains("application/ld+json"));
            assertTrue(detailResponse.body().contains("product-quantity"));
            assertTrue(detailResponse.body().contains("rel=\"canonical\""));

            String productId = productLink.group(1).substring(productLink.group(1).lastIndexOf('-') + 1);
            HttpRequest legacyRequest = HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/products/" + productId))
                    .GET()
                    .build();
            assertEquals(200, HttpClient.newHttpClient()
                    .send(legacyRequest, HttpResponse.BodyHandlers.ofString()).statusCode());
        }

        Matcher categoryLink = Pattern.compile("href=\"/products\\?categoryId=(\\d+)\"")
                .matcher(response.body());
        if (categoryLink.find()) {
            HttpRequest categoryRequest = HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/products?categoryId=" + categoryLink.group(1)))
                    .GET()
                    .build();
            HttpResponse<String> categoryResponse = HttpClient.newHttpClient()
                    .send(categoryRequest, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, categoryResponse.statusCode());
        }

        HttpRequest suggestionsRequest = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/products/suggestions?keyword=Hu"))
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> suggestionsResponse = HttpClient.newHttpClient()
                .send(suggestionsRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, suggestionsResponse.statusCode());
        assertTrue(suggestionsResponse.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));
        assertTrue(suggestionsResponse.body().contains("\"url\":\"/san-pham/"));
    }
}
