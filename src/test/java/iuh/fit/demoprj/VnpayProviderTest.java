package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.Payment;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.service.payment.PaymentProvider.PaymentVerification;
import iuh.fit.demoprj.service.payment.VnpayProvider;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Kiểm tra chữ ký VNPay theo đúng spec (HMAC SHA512 trên tham số đã sort +
 * URL-encode), độc lập với code trong VnpayProvider: test tự tính chữ ký
 * bằng javax.crypto thay vì gọi lại hàm của provider.
 */
class VnpayProviderTest {

    private static final String SECRET = "testsecret1234567890abcdefghijkl";
    private static final String TMN_CODE = "TESTCODE";

    private VnpayProvider provider() {
        return new VnpayProvider(TMN_CODE, SECRET,
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "https://example.com", 30);
    }

    private CustomerOrder orderWithId(long id, long totalVnd) {
        UserAccount customer = new UserAccount("Khách hàng", "customer@example.com", "password", Role.CUSTOMER);
        CustomerOrder order = new CustomerOrder(customer, BigDecimal.valueOf(totalVnd));
        ReflectionTestUtils.setField(order, "id", id);
        return order;
    }

    @Test
    void createPaymentUrlContainsRequiredParams() {
        CustomerOrder order = orderWithId(123L, 1_890_000L);
        Payment payment = new Payment(order, "VNPAY", "HG123_1", 1_890_000L);
        String url = provider().createPaymentUrl(order, payment, "127.0.0.1");

        assertTrue(url.startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"));
        Map<String, String> params = parseQuery(url);
        assertEquals(TMN_CODE, params.get("vnp_TmnCode"));
        assertEquals("189000000", params.get("vnp_Amount")); // tổng VND x 100
        assertEquals("HG123_1", params.get("vnp_TxnRef"));
        assertEquals("VND", params.get("vnp_CurrCode"));
        assertEquals("https://example.com/payment/return", params.get("vnp_ReturnUrl"));
        assertEquals(128, params.get("vnp_SecureHash").length()); // SHA512 hex
    }

    @Test
    void verifyCallbackAcceptsIndependentlySignedSuccessResponse() {
        CustomerOrder order = orderWithId(123L, 1_890_000L);
        Payment payment = new Payment(order, "VNPAY", "HG123_1", 1_890_000L);
        Map<String, String> params = new TreeMap<>(parseQuery(provider().createPaymentUrl(order, payment, "127.0.0.1")));
        params.remove("vnp_SecureHash");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_TransactionNo", "12345678");
        params.put("vnp_SecureHash", sign(params));

        PaymentVerification verification = provider().verifyCallback(params);
        assertTrue(verification.signatureValid());
        assertTrue(verification.success());
        assertEquals("HG123_1", verification.txnRef());
        assertEquals(1_890_000L, verification.amount());
        assertEquals("00", verification.responseCode());
    }

    @Test
    void verifyCallbackRejectsTamperedAmount() {
        CustomerOrder order = orderWithId(123L, 1_890_000L);
        Payment payment = new Payment(order, "VNPAY", "HG123_1", 1_890_000L);
        Map<String, String> params = new TreeMap<>(parseQuery(provider().createPaymentUrl(order, payment, "127.0.0.1")));
        params.remove("vnp_SecureHash");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_SecureHash", sign(params));
        params.put("vnp_Amount", "189000001"); // sửa sau khi ký

        assertFalse(provider().verifyCallback(params).signatureValid());
    }

    @Test
    void verifyCallbackRejectsWrongSecret() {
        CustomerOrder order = orderWithId(123L, 1_890_000L);
        Payment payment = new Payment(order, "VNPAY", "HG123_1", 1_890_000L);
        Map<String, String> params = new TreeMap<>(parseQuery(provider().createPaymentUrl(order, payment, "127.0.0.1")));
        params.remove("vnp_SecureHash");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_SecureHash", sign(params));

        VnpayProvider otherSecret = new VnpayProvider(TMN_CODE, "differentsecret0000000000000000",
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "https://example.com", 30);
        assertFalse(otherSecret.verifyCallback(params).signatureValid());
    }

    @Test
    void verifyCallbackReportsFailedPayment() {
        CustomerOrder order = orderWithId(123L, 1_890_000L);
        Payment payment = new Payment(order, "VNPAY", "HG123_1", 1_890_000L);
        Map<String, String> params = new TreeMap<>(parseQuery(provider().createPaymentUrl(order, payment, "127.0.0.1")));
        params.remove("vnp_SecureHash");
        params.put("vnp_ResponseCode", "24"); // user hủy ở cổng
        params.put("vnp_TransactionStatus", "02");
        params.put("vnp_SecureHash", sign(params));

        PaymentVerification verification = provider().verifyCallback(params);
        assertTrue(verification.signatureValid());
        assertFalse(verification.success());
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
    private static String sign(Map<String, String> params) {
        String hashData = params.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isEmpty())
                .sorted(Map.Entry.comparingByKey())
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return hmacSha512(SECRET, hashData);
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
