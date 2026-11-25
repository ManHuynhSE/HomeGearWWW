package iuh.fit.demoprj.service.payment;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.Payment;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * VNPay sandbox/production, API v2.1.0.
 * Chữ ký HMAC SHA512 trên các tham số vnp_* đã sắp xếp theo key, giá trị
 * URL-encode — giống hệt mẫu chính thức của VNPay. Không gửi
 * vnp_SecureHashType (VNPay cũng loại nó ra khi tự tính lại chữ ký).
 */
@Component
public class VnpayProvider implements PaymentProvider {

    private static final DateTimeFormatter VNPAY_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private final String tmnCode;
    private final String hashSecret;
    private final String payUrl;
    private final String returnUrl;
    private final String ipnUrl;
    private final int expireMinutes;

    public VnpayProvider(
            @Value("${homegear.payment.vnpay.tmn-code:}") String tmnCode,
            @Value("${homegear.payment.vnpay.hash-secret:}") String hashSecret,
            @Value("${homegear.payment.vnpay.pay-url:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}") String payUrl,
            @Value("${homegear.payment.base-url:http://localhost:8080}") String baseUrl,
            @Value("${homegear.payment.expiry-minutes:30}") int expireMinutes) {
        this.tmnCode = tmnCode == null ? "" : tmnCode.trim();
        this.hashSecret = hashSecret == null ? "" : hashSecret.trim();
        this.payUrl = payUrl;
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        this.returnUrl = base + "/payment/return";
        this.ipnUrl = base + "/payment/ipn/vnpay";
        this.expireMinutes = expireMinutes;
    }

    @Override
    public String providerCode() {
        return "VNPAY";
    }

    @Override
    public boolean isConfigured() {
        return !tmnCode.isBlank() && !hashSecret.isBlank();
    }

    @Override
    public String createPaymentUrl(CustomerOrder order, Payment payment, String clientIp) {
        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", tmnCode);
        // VNPay tính tiền theo xu: tổng VND x 100, không thập phân.
        params.put("vnp_Amount", String.valueOf(payment.getAmount() * 100L));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", payment.getTxnRef());
        params.put("vnp_OrderInfo", "Thanh toan don hang #" + order.getId());
        params.put("vnp_OrderType", "other");
        params.put("vnp_Locale", "vn");
        params.put("vnp_ReturnUrl", returnUrl);
        params.put("vnp_IpAddr", clientIp == null || clientIp.isBlank() ? "127.0.0.1" : clientIp);
        ZonedDateTime now = ZonedDateTime.now(VIETNAM);
        params.put("vnp_CreateDate", now.format(VNPAY_DATE));
        params.put("vnp_ExpireDate", now.plusMinutes(expireMinutes).format(VNPAY_DATE));
        String hashData = buildHashData(params);
        String query = buildQuery(params) + "&vnp_SecureHash=" + hmacSha512(hashSecret, hashData);
        return payUrl + "?" + query;
    }

    @Override
    public PaymentVerification verifyCallback(Map<String, String> params) {
        String receivedHash = params.get("vnp_SecureHash");
        Map<String, String> fields = new TreeMap<>();
        params.forEach((key, value) -> {
            if (value != null && !value.isEmpty()
                    && !"vnp_SecureHash".equals(key) && !"vnp_SecureHashType".equals(key)) {
                fields.put(key, value);
            }
        });
        boolean signatureValid = receivedHash != null && !receivedHash.isBlank()
                && receivedHash.equalsIgnoreCase(hmacSha512(hashSecret, buildHashData(fields)));
        String txnRef = params.get("vnp_TxnRef");
        long amount = -1;
        try {
            amount = Long.parseLong(params.getOrDefault("vnp_Amount", "-1")) / 100L;
        } catch (NumberFormatException ignored) {
        }
        String responseCode = params.get("vnp_ResponseCode");
        boolean success = signatureValid
                && "00".equals(responseCode)
                && "00".equals(params.get("vnp_TransactionStatus"));
        return new PaymentVerification(txnRef, amount, responseCode, signatureValid, success);
    }

    /** key=giá-trị-đã-encode nối bằng &, key đã sắp xếp — đúng mẫu của VNPay. */
    private static String buildHashData(Map<String, String> params) {
        StringBuilder hashData = new StringBuilder();
        params.forEach((key, value) -> {
            if (value != null && !value.isEmpty()) {
                if (hashData.length() > 0) hashData.append('&');
                hashData.append(key).append('=').append(encode(value));
            }
        });
        return hashData.toString();
    }

    private static String buildQuery(Map<String, String> params) {
        StringBuilder query = new StringBuilder();
        params.forEach((key, value) -> {
            if (value != null && !value.isEmpty()) {
                if (query.length() > 0) query.append('&');
                query.append(URLEncoder.encode(key, StandardCharsets.UTF_8))
                        .append('=')
                        .append(encode(value));
            }
        });
        return query.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    static String hmacSha512(String key, String data) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA512");
            hmac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            byte[] bytes = hmac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Không tính được chữ ký HMAC SHA512.", ex);
        }
    }
}
