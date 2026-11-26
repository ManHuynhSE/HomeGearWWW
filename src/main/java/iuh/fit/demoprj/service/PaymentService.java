package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.OrderItem;
import iuh.fit.demoprj.model.entity.Payment;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.PaymentRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.service.payment.PaymentProvider;
import iuh.fit.demoprj.service.metrics.BusinessMetrics;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Điều phối thanh toán online: tạo lần thử thanh toán, xử lý callback
 * (return URL / IPN) và dọn đơn quá hạn chưa trả.
 *
 * Quy tắc an toàn (theo plan đã chốt):
 * - Chỉ IPN mới đổi trạng thái đơn; return URL chỉ để hiển thị.
 * - Callback chỉ được tin khi chữ ký đúng VÀ txnRef tồn tại VÀ số tiền
 *   khớp đúng với Payment trong DB.
 * - IPN có thể gọi nhiều lần: đã SUCCESS thì trả về ngay, không xử lý lại.
 */
@Service
public class PaymentService {

    public enum CallbackOutcome {
        SUCCESS, ALREADY_PROCESSED, INVALID_SIGNATURE, NOT_FOUND, INVALID_AMOUNT, FAILED
    }

    public record CallbackResult(CallbackOutcome outcome, Payment payment, CustomerOrder order) {
    }

    /** Dữ liệu chỉ để hiển thị ở trang kết quả — không đổi trạng thái đơn. */
    public record ReturnView(String result, Long orderId, Long amount, String txnRef) {
    }

    private final PaymentRepository payments;
    private final CustomerOrderRepository orders;
    private final ProductRepository products;
    private final List<PaymentProvider> providers;
    private final MailService mailService;
    private final BusinessMetrics metrics;

    @Value("${homegear.store.payment.vnpay-enabled:false}")
    private boolean vnpayEnabledFlag;

    @Value("${homegear.payment.expiry-minutes:30}")
    private int expiryMinutes;

    public PaymentService(PaymentRepository payments, CustomerOrderRepository orders,
                          ProductRepository products, List<PaymentProvider> providers,
                          MailService mailService, BusinessMetrics metrics) {
        this.payments = payments;
        this.orders = orders;
        this.products = products;
        this.providers = providers;
        this.mailService = mailService;
        this.metrics = metrics;
    }

    public boolean isVnpayAvailable() {
        return vnpayEnabledFlag && providers.stream()
                .anyMatch(p -> "VNPAY".equals(p.providerCode()) && p.isConfigured());
    }

    /** IP thật của user (qua tunnel/proxy Cloudflare) để gửi sang VNPay. */
    public static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        String cfIp = request.getHeader("CF-Connecting-IP");
        if (cfIp != null && !cfIp.isBlank()) return cfIp.trim();
        return request.getRemoteAddr();
    }

    /**
     * Tạo một lần thử thanh toán mới cho đơn (txnRef mới mỗi lần), hết hạn
     * các lần thử PENDING cũ của cùng đơn rồi trả URL sang cổng thanh toán.
     */
    @Transactional
    public String createPaymentUrl(CustomerOrder order, String providerCode, String clientIp) {
        PaymentProvider provider = findProvider(providerCode);
        for (Payment old : payments.findByOrderIdAndStatus(order.getId(), "PENDING")) {
            old.setStatus("EXPIRED");
            payments.save(old);
        }
        String txnRef = "HG" + order.getId() + "_"
                + System.currentTimeMillis() + ThreadLocalRandom.current().nextInt(1000, 9999);
        Payment payment = new Payment(order, providerCode, txnRef, toVnd(order.getTotal()));
        payments.save(payment);
        metrics.paymentAttemptCreated(providerCode);
        return provider.createPaymentUrl(order, payment, clientIp);
    }

    /**
     * Xử lý callback của cổng thanh toán (IPN). Đây là nơi duy nhất đổi
     * trạng thái đơn theo kết quả thanh toán.
     */
    @Transactional
    public CallbackResult handleCallback(String providerCode, Map<String, String> params,
                                         String rawResponse) {
        PaymentProvider provider = findProvider(providerCode);
        PaymentProvider.PaymentVerification verification = provider.verifyCallback(params);
        if (!verification.signatureValid()) {
            metrics.ipnOutcome("invalid_signature");
            return new CallbackResult(CallbackOutcome.INVALID_SIGNATURE, null, null);
        }
        if (verification.txnRef() == null) {
            metrics.ipnOutcome("not_found");
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        Payment payment = payments.findByTxnRef(verification.txnRef()).orElse(null);
        if (payment == null) {
            metrics.ipnOutcome("not_found");
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        payment.setResponseCode(verification.responseCode());
        payment.setRawResponse(rawResponse);
        CustomerOrder order = payment.getOrder();
        if ("SUCCESS".equals(payment.getStatus())) {
            // IPN gọi lại: ghi nhận response mới nhất, không xử lý lại.
            payments.save(payment);
            metrics.ipnOutcome("already_processed");
            return new CallbackResult(CallbackOutcome.ALREADY_PROCESSED, payment, order);
        }
        if (verification.amount() != payment.getAmount()) {
            payment.setStatus("FAILED");
            payments.save(payment);
            metrics.ipnOutcome("invalid_amount");
            return new CallbackResult(CallbackOutcome.INVALID_AMOUNT, payment, order);
        }
        if (verification.success()) {
            payment.setStatus("SUCCESS");
            payments.save(payment);
            if ("AWAITING_PAYMENT".equals(order.getStatus())) {
                // Trường hợp thường: đơn đang chờ trả -> thành đơn mới đã trả tiền.
                order.setStatus("NEW");
                order.setPaymentStatus("PAID");
                orders.save(order);
                sendConfirmationMail(order);
            } else {
                // Đơn đã bị hủy/hết hạn trước khi IPN về: tiền đã vào nhưng đơn
                // không tự sống lại — ghi nhận PAID để admin đối soát tay.
                order.setPaymentStatus("PAID");
                orders.save(order);
            }
            metrics.ipnOutcome("success");
            return new CallbackResult(CallbackOutcome.SUCCESS, payment, order);
        }
        payment.setStatus("FAILED");
        payments.save(payment);
        order.setPaymentStatus("FAILED");
        orders.save(order);
        metrics.ipnOutcome("failed");
        return new CallbackResult(CallbackOutcome.FAILED, payment, order);
    }

    /**
     * Dữ liệu hiển thị ở trang kết quả sau khi user quay về từ cổng thanh
     * toán. Chỉ đọc DB, không đổi bất cứ trạng thái nào.
     */
    @Transactional(readOnly = true)
    public ReturnView buildReturnView(String providerCode, Map<String, String> params) {
        PaymentProvider provider = findProvider(providerCode);
        PaymentProvider.PaymentVerification verification = provider.verifyCallback(params);
        if (!verification.signatureValid() || verification.txnRef() == null) {
            return new ReturnView("INVALID", null, null, verification.txnRef());
        }
        Payment payment = payments.findByTxnRef(verification.txnRef()).orElse(null);
        if (payment == null) {
            return new ReturnView("NOT_FOUND", null, null, verification.txnRef());
        }
        CustomerOrder order = payment.getOrder();
        if (!verification.success()) {
            return new ReturnView("FAILED", order.getId(), payment.getAmount(), payment.getTxnRef());
        }
        if ("PAID".equals(order.getPaymentStatus()) && "SUCCESS".equals(payment.getStatus())) {
            return new ReturnView("SUCCESS", order.getId(), payment.getAmount(), payment.getTxnRef());
        }
        // Chữ ký + mã kết quả đều đúng nhưng IPN chưa kịp cập nhật đơn.
        return new ReturnView("PROCESSING", order.getId(), payment.getAmount(), payment.getTxnRef());
    }

    /** Trạng thái thanh toán của một lần thử — tra bằng mã giao dịch. */
    public record PaymentStatusView(String result, Long orderId, String orderStatus, String paymentStatus) {
    }

    /**
     * Trạng thái thanh toán hiện tại, tra cứu bằng mã giao dịch (txnRef).
     * Chỉ đọc, không đổi trạng thái. txnRef đã in sẵn trên trang kết quả
     * nên endpoint này không lộ thêm thông tin gì so với trang đó; nó
     * phải mở public vì trình duyệt quay về từ VNPay có thể không còn
     * session đăng nhập (vd: hết hạn giữa lúc thanh toán).
     */
    @Transactional(readOnly = true)
    public PaymentStatusView paymentStatusByTxnRef(String txnRef) {
        if (txnRef == null || txnRef.isBlank()) return null;
        Payment payment = payments.findByTxnRef(txnRef).orElse(null);
        if (payment == null) return null;
        CustomerOrder order = payment.getOrder();
        String paymentStatus = order.getPaymentStatus() == null ? "UNPAID" : order.getPaymentStatus();
        String result = switch (paymentStatus) {
            case "PAID" -> "SUCCESS";
            case "FAILED" -> "FAILED";
            default -> "PROCESSING";
        };
        return new PaymentStatusView(result, order.getId(), order.getStatus(), paymentStatus);
    }

    /**
     * Dọn đơn online quá hạn chưa trả: hủy đơn, hoàn kho, hết hạn các lần
     * thử PENDING. Chạy mỗi 5 phút.
     */
    @Scheduled(fixedDelay = 300_000)
    @Transactional
    public void expireStaleAwaitingPayments() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(expiryMinutes);
        List<CustomerOrder> stale = orders.findByStatusAndCreatedAtBefore("AWAITING_PAYMENT", cutoff);
        for (CustomerOrder order : stale) {
            for (OrderItem item : order.getItems()) {
                Product product = item.getProduct();
                if (product != null) {
                    product.setStock(product.getStock() + item.getQuantity());
                    products.save(product);
                }
            }
            for (Payment payment : payments.findByOrderIdAndStatus(order.getId(), "PENDING")) {
                payment.setStatus("EXPIRED");
                payments.save(payment);
            }
            order.setStatus("CANCELLED");
            order.setPaymentStatus("EXPIRED");
            orders.save(order);
        }
        metrics.ordersExpired(stale.size());
    }

    private PaymentProvider findProvider(String providerCode) {
        return providers.stream()
                .filter(p -> p.providerCode().equals(providerCode))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Phương thức thanh toán không được hỗ trợ."));
    }

    private void sendConfirmationMail(CustomerOrder order) {
        if (mailService == null) return;
        try {
            mailService.sendOrderConfirmation(order);
        } catch (Exception ignored) {
            // Mail lỗi không được làm hỏng callback: VNPay vẫn cần RspCode 00.
        }
    }

    /** Tổng tiền VND thành số nguyên (giá và phí ship đều là số nguyên đồng). */
    static long toVnd(BigDecimal total) {
        return total.longValueExact();
    }
}
