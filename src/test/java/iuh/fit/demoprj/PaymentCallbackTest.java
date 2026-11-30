package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.Payment;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CategoryRepository;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.PaymentRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.service.PaymentService;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * Luồng VNPay end-to-end trên MockMvc: checkout chọn VNPay -> redirect sang
 * sandbox -> IPN báo thành công -> đơn thành NEW + đã trả tiền; IPN gọi lại,
 * sai chữ ký, sai số tiền đều không làm đổi trạng thái sai.
 * Chạy trong transaction và rollback nên không làm bẩn DB dev.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentCallbackTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private CustomerOrderRepository orderRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Value("${homegear.payment.vnpay.hash-secret}")
    private String hashSecret;

    private static final String ADMIN_EMAIL = "admin@demoprj.local";

    private Long testProductId;

    /**
     * Test tự tạo dữ liệu của nó (tài khoản admin + 1 sản phẩm) thay vì dựa vào
     * dữ liệu seed trong DB — DB trống trên CI không có admin@demoprj.local
     * cũng không có sản phẩm id 33 nên 8 test dùng createVnpayOrder đều rớt.
     * Chạy trong transaction của test nên rollback sau mỗi test.
     */
    @BeforeEach
    void setUpTestData() {
        if (userAccountRepository.findByEmailIgnoreCase(ADMIN_EMAIL).isEmpty()) {
            userAccountRepository.save(new UserAccount("Administrator", ADMIN_EMAIL,
                    "test-password-not-used", Role.ADMIN));
        }
        Category category = categoryRepository.findAll().stream().findFirst()
                .orElseGet(() -> categoryRepository.save(new Category("Thiết bị kiểm thử")));
        Product product = productRepository.save(new Product("Máy lọc không khí HEPA kiểm thử",
                BigDecimal.valueOf(3290000), 10, "Sản phẩm tạo cho test VNPay.", category));
        testProductId = product.getId();
    }

    private CustomerOrder createVnpayOrder() {
        return orderService.checkout(ADMIN_EMAIL, Map.of(testProductId, 1),
                "Người nhận", "0912345678", "1 Đường A, TP HCM",
                BigDecimal.valueOf(500_000), BigDecimal.valueOf(30_000),
                UUID.randomUUID().toString(), "VNPAY");
    }

    private Map<String, String> signedResponseParams(CustomerOrder order) {
        String payUrl = paymentService.createPaymentUrl(order, "VNPAY", "127.0.0.1");
        assertTrue(payUrl.startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"));
        Map<String, String> params = new TreeMap<>(parseQuery(payUrl));
        params.remove("vnp_SecureHash");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_TransactionNo", "12345678");
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_PayDate", "20261125120000");
        params.put("vnp_SecureHash", sign(params));
        return params;
    }

    private static MockHttpServletRequestBuilder withParams(MockHttpServletRequestBuilder builder,
                                                            Map<String, String> params) {
        params.forEach(builder::queryParam);
        return builder;
    }

    @Test
    void checkoutWithVnpayRedirectsToSandbox() throws Exception {
        String token = UUID.randomUUID().toString();
        MvcResult result = mockMvc.perform(post("/checkout")
                        .with(user(ADMIN_EMAIL).roles("ADMIN"))
                        .with(csrf())
                        .sessionAttrs(Map.of("cart", Map.of(testProductId, 1), "checkoutToken", token))
                        .param("checkoutToken", token)
                        .param("recipientName", "Người nhận")
                        .param("recipientPhone", "0912345678")
                        .param("shippingAddress", "1 Đường A, TP HCM")
                        .param("paymentMethod", "VNPAY"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String redirectedUrl = result.getResponse().getRedirectedUrl();
        assertTrue(redirectedUrl.startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"),
                redirectedUrl);
        CustomerOrder order = orderRepository.findByCheckoutToken(token).orElseThrow();
        assertEquals("AWAITING_PAYMENT", order.getStatus());
        assertEquals("VNPAY", order.getPaymentMethod());
    }

    @Test
    void ipnSuccessMarksOrderPaidAndIsIdempotent() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);

        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("00"));
        CustomerOrder paid = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals("NEW", paid.getStatus());
        assertEquals("PAID", paid.getPaymentStatus());
        assertEquals("SUCCESS", paymentRepository.findByOrderId(order.getId()).get(0).getStatus());

        // IPN gọi lại lần nữa: vẫn 00, không xử lý lại.
        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("00"));
        assertEquals(1, paymentRepository.findByOrderId(order.getId()).size());
        assertEquals("NEW", orderRepository.findById(order.getId()).orElseThrow().getStatus());
    }

    @Test
    void ipnInvalidSignatureIsRejected() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);
        params.put("vnp_Amount", "999999999"); // sửa sau khi ký

        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("97"));
        assertEquals("AWAITING_PAYMENT",
                orderRepository.findById(order.getId()).orElseThrow().getStatus());
        assertEquals("PENDING", paymentRepository.findByOrderId(order.getId()).get(0).getStatus());
    }

    @Test
    void ipnWrongAmountIsRejected() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);
        // Ký lại với số tiền sai (chữ ký đúng, số tiền không khớp DB).
        params.put("vnp_Amount", String.valueOf(Long.parseLong(params.get("vnp_Amount")) + 100));
        params.put("vnp_SecureHash", sign(params));

        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("04"));
        assertEquals("AWAITING_PAYMENT",
                orderRepository.findById(order.getId()).orElseThrow().getStatus());
    }

    @Test
    void returnPageShowsSuccessAfterIpnAndProcessingBefore() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);

        // IPN chưa về: trang kết quả báo đang xác nhận.
        mockMvc.perform(withParams(get("/payment/return"), params))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Đang xác nhận thanh toán")));

        // IPN về rồi: trang kết quả báo thành công.
        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(jsonPath("$.RspCode").value("00"));
        mockMvc.perform(withParams(get("/payment/return"), params))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Thanh toán thành công")));
    }

    @Test
    void paymentStatusPollingReportsProcessingThenSuccess() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);
        String txnRef = params.get("vnp_TxnRef");

        // IPN chưa về: đang xử lý — không cần đăng nhập (trình duyệt quay về
        // từ VNPay có thể không còn session).
        mockMvc.perform(get("/payment/status").param("txnRef", txnRef))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("PROCESSING"))
                .andExpect(jsonPath("$.orderId").value(order.getId()));

        // IPN về: đã thanh toán.
        mockMvc.perform(withParams(get("/payment/ipn/vnpay"), params))
                .andExpect(jsonPath("$.RspCode").value("00"));
        mockMvc.perform(get("/payment/status").param("txnRef", txnRef))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));
    }

    @Test
    void paymentStatusUnknownTxnRefIsNotFound() throws Exception {
        mockMvc.perform(get("/payment/status").param("txnRef", "HG999_12345678901234567"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/payment/status"))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnPagePollsForStatusWhileProcessing() throws Exception {
        CustomerOrder order = createVnpayOrder();
        Map<String, String> params = signedResponseParams(order);

        mockMvc.perform(withParams(get("/payment/return"), params))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Đang xác nhận thanh toán")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/payment/status?txnRef=")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "data-txn-ref=\"" + params.get("vnp_TxnRef") + "\"")));
    }

    @Test
    void expireStaleAwaitingPaymentCancelsOrderAndRestoresStock() {
        CustomerOrder order = createVnpayOrder();
        // Đơn chờ trả thật sự có một lần thử thanh toán PENDING.
        paymentService.createPaymentUrl(order, "VNPAY", "127.0.0.1");
        int stockAfterCheckout = productRepository.findById(testProductId).orElseThrow().getStock();
        ReflectionTestUtils.setField(order, "createdAt", LocalDateTime.now().minusMinutes(31));
        orderRepository.save(order);

        paymentService.expireStaleAwaitingPayments();

        CustomerOrder expired = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals("CANCELLED", expired.getStatus());
        assertEquals("EXPIRED", expired.getPaymentStatus());
        assertEquals("EXPIRED", paymentRepository.findByOrderId(order.getId()).get(0).getStatus());
        assertEquals(stockAfterCheckout + 1, productRepository.findById(testProductId).orElseThrow().getStock());
    }

    private static Map<String, String> parseQuery(String url) {
        String query = url.substring(url.indexOf('?') + 1);
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            int i = pair.indexOf('=');
            params.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return params;
    }

    /** Chữ ký tính độc lập theo spec VNPay (không dùng code của provider). */
    private String sign(Map<String, String> params) {
        Map<String, String> fields = new TreeMap<>(params);
        fields.remove("vnp_SecureHash");
        String hashData = fields.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isEmpty())
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return hmacSha512(hashSecret, hashData);
    }

    private static String hmacSha512(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            byte[] bytes = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
