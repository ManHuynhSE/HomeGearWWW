package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.OrderItem;
import iuh.fit.demoprj.model.entity.UserAccount;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * Sends the store's emails through the configured SMTP server (Gmail SMTP,
 * see {@code MAIL_USERNAME} / {@code MAIL_APP_PASSWORD} in {@code .env}).
 * Sending is fail-soft: when no sender is configured, or the SMTP server
 * rejects the message, the call logs a warning and returns {@code false}
 * instead of failing the request that triggered it (checkout, password
 * reset) — the order is already saved by then.
 */
@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private static final NumberFormat VND = NumberFormat.getIntegerInstance(new Locale("vi", "VN"));

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String baseUrl;

    public MailService(JavaMailSender mailSender,
                       @Value("${homegear.mail.from:}") String fromAddress,
                       @Value("${homegear.store.base-url:http://localhost:8080}") String baseUrl) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.baseUrl = baseUrl;
    }

    public boolean isEnabled() {
        return fromAddress != null && !fromAddress.isBlank();
    }

    public boolean sendOrderConfirmation(CustomerOrder order) {
        if (!isEnabled()) {
            log.warn("Bỏ qua email xác nhận đơn #{}: chưa cấu hình địa chỉ gửi (MAIL_USERNAME).",
                    order.getId());
            return false;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(order.getCustomer().getEmail());
            helper.setSubject("Xác nhận đơn hàng #" + order.getId() + " - HomeGear");
            helper.setText(buildOrderConfirmationHtml(order), true);
            mailSender.send(message);
            log.info("Đã gửi email xác nhận đơn #{} đến {}.", order.getId(),
                    order.getCustomer().getEmail());
            return true;
        } catch (Exception ex) {
            log.warn("Không gửi được email xác nhận đơn #{}: {}", order.getId(), ex.getMessage());
            return false;
        }
    }

    public boolean sendPasswordReset(UserAccount account, String token) {
        if (!isEnabled()) {
            log.warn("Bỏ qua email đặt lại mật khẩu cho {}: chưa cấu hình địa chỉ gửi (MAIL_USERNAME).",
                    account.getEmail());
            return false;
        }
        try {
            String resetUrl = baseUrl + "/reset-password?token=" + token;
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(account.getEmail());
            helper.setSubject("Đặt lại mật khẩu - HomeGear");
            helper.setText(buildPasswordResetHtml(account, resetUrl), true);
            mailSender.send(message);
            log.info("Đã gửi email đặt lại mật khẩu đến {}.", account.getEmail());
            return true;
        } catch (Exception ex) {
            log.warn("Không gửi được email đặt lại mật khẩu cho {}: {}", account.getEmail(), ex.getMessage());
            return false;
        }
    }

    private String buildOrderConfirmationHtml(CustomerOrder order) {
        StringBuilder rows = new StringBuilder();
        for (OrderItem item : order.getItems()) {
            rows.append("<tr><td>").append(escape(item.getProduct().getName())).append("</td>")
                    .append("<td style=\"text-align:center\">").append(item.getQuantity()).append("</td>")
                    .append("<td style=\"text-align:right\">").append(formatVnd(item.getUnitPrice())).append("</td>")
                    .append("<td style=\"text-align:right\">").append(formatVnd(item.getSubtotal())).append("</td></tr>");
        }
        BigDecimal subtotal = order.getTotal().subtract(nullSafe(order.getShippingFee()));
        return "<html><body style=\"font-family:sans-serif;color:#222\">"
                + "<h2>Xác nhận đơn hàng #" + order.getId() + "</h2>"
                + "<p>Chào " + escape(order.getRecipientName()) + ",</p>"
                + "<p>Cảm ơn bạn đã mua sắm tại HomeGear. Đơn hàng của bạn đã được ghi nhận:</p>"
                + "<table border=\"1\" cellpadding=\"8\" cellspacing=\"0\" style=\"border-collapse:collapse\">"
                + "<tr><th>Sản phẩm</th><th>Số lượng</th><th>Đơn giá</th><th>Thành tiền</th></tr>"
                + rows
                + "</table>"
                + "<p>Tiền hàng: " + formatVnd(subtotal) + "<br>"
                + "Phí vận chuyển: " + formatVnd(order.getShippingFee()) + "<br>"
                + "<strong>Tổng thanh toán: " + formatVnd(order.getTotal()) + "</strong></p>"
                + "<p>Phương thức thanh toán: " + escape(order.getPaymentMethod())
                + "<br>Địa chỉ giao hàng: " + escape(order.getShippingAddress()) + "</p>"
                + "<p><a href=\"" + baseUrl + "/orders/" + order.getId() + "\">Xem đơn hàng</a></p>"
                + "<p>HomeGear</p></body></html>";
    }

    private String buildPasswordResetHtml(UserAccount account, String resetUrl) {
        return "<html><body style=\"font-family:sans-serif;color:#222\">"
                + "<h2>Đặt lại mật khẩu</h2>"
                + "<p>Chào " + escape(account.getFullName()) + ",</p>"
                + "<p>Bạn (hoặc ai đó) đã yêu cầu đặt lại mật khẩu cho tài khoản HomeGear này. "
                + "Nhấn vào liên kết dưới đây để đặt mật khẩu mới. Liên kết có hiệu lực trong 30 phút "
                + "và chỉ dùng được một lần.</p>"
                + "<p><a href=\"" + resetUrl + "\">Đặt lại mật khẩu</a></p>"
                + "<p>Nếu bạn không yêu cầu, hãy bỏ qua email này — mật khẩu hiện tại vẫn giữ nguyên.</p>"
                + "<p>HomeGear</p></body></html>";
    }

    private static String formatVnd(BigDecimal amount) {
        return VND.format(nullSafe(amount)) + " ₫";
    }

    private static BigDecimal nullSafe(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
