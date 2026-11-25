package iuh.fit.demoprj.service.payment;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.Payment;
import java.util.Map;

/**
 * Một cổng thanh toán online (VNPay, MoMo...). Mỗi provider tự biết cách
 * tạo URL thanh toán và kiểm tra chữ ký callback của mình.
 */
public interface PaymentProvider {

    /** Mã provider, vd "VNPAY" — trùng với Payment.provider và CustomerOrder.paymentMethod. */
    String providerCode();

    /** true khi đã cấu hình đủ key để dùng được (thiếu key coi như chưa bật). */
    default boolean isConfigured() {
        return true;
    }

    /** URL đẩy user sang cổng thanh toán cho lần thử này. */
    String createPaymentUrl(CustomerOrder order, Payment payment, String clientIp);

    /** Kiểm tra chữ ký + mã kết quả của callback (return URL hoặc IPN). */
    PaymentVerification verifyCallback(Map<String, String> params);

    record PaymentVerification(String txnRef, long amount, String responseCode,
                               boolean signatureValid, boolean success) {
    }
}
