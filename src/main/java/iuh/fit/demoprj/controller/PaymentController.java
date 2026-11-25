package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.service.PaymentService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Callback thanh toán online.
 * - GET /payment/return: trình duyệt user quay về sau khi trả — CHỈ hiển thị,
 *   không đổi trạng thái đơn (trạng thái chỉ đổi theo IPN).
 * - /payment/ipn/*: server cổng thanh toán gọi thẳng vào — nguồn sự thật,
 *   đổi trạng thái đơn tại đây.
 */
@Controller
public class PaymentController {

    private final PaymentService paymentService;
    private final OrderService orders;

    public PaymentController(PaymentService paymentService, OrderService orders) {
        this.paymentService = paymentService;
        this.orders = orders;
    }

    @GetMapping("/payment/return")
    public String paymentReturn(@RequestParam Map<String, String> params, Model model) {
        String providerCode = params.containsKey("vnp_TxnRef") ? "VNPAY" : null;
        if (providerCode == null) {
            model.addAttribute("result", "INVALID");
            return "payment-result";
        }
        PaymentService.ReturnView view = paymentService.buildReturnView(providerCode, params);
        model.addAttribute("result", view.result());
        model.addAttribute("orderId", view.orderId());
        model.addAttribute("amount", view.amount());
        model.addAttribute("txnRef", view.txnRef());
        return "payment-result";
    }

    /**
     * Trạng thái thanh toán hiện tại — trang kết quả tự hỏi (poll) để đổi
     * sang "thành công" khi IPN về, thay vì đứng yên ở "đang xác nhận".
     * Tra bằng mã giao dịch (txnRef), không yêu cầu đăng nhập: trình duyệt
     * quay về từ VNPay có thể không còn session, và txnRef đã in sẵn trên
     * chính trang kết quả nên không lộ thêm thông tin gì.
     *
     */
    @GetMapping("/payment/status")
    @ResponseBody
    public ResponseEntity<Map<String, String>> paymentStatus(
            @RequestParam(required = false) String txnRef) {
        PaymentService.PaymentStatusView view = paymentService.paymentStatusByTxnRef(txnRef);
        if (view == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(Map.of(
                "result", view.result(),
                "orderId", String.valueOf(view.orderId()),
                "orderStatus", view.orderStatus(),
                "paymentStatus", view.paymentStatus()));
    }

    @RequestMapping(value = "/payment/ipn/vnpay",
            method = {RequestMethod.GET, RequestMethod.POST})
    @ResponseBody
    public Map<String, String> vnpayIpn(@RequestParam Map<String, String> params,
                                        HttpServletRequest request) {
        PaymentService.CallbackResult result = paymentService.handleCallback(
                "VNPAY", params, rawRequestData(request, params));
        return switch (result.outcome()) {
            case SUCCESS, ALREADY_PROCESSED, FAILED ->
                    Map.of("RspCode", "00", "Message", "Confirm Success");
            case INVALID_SIGNATURE -> Map.of("RspCode", "97", "Message", "Invalid signature");
            case NOT_FOUND -> Map.of("RspCode", "01", "Message", "Order not found");
            case INVALID_AMOUNT -> Map.of("RspCode", "04", "Message", "Invalid amount");
        };
    }

    /** Thanh toán lại cho đơn đang chờ trả (chủ đơn mới được làm). */
    @GetMapping("/checkout/pay/{orderId}")
    public String repay(@PathVariable Long orderId, Authentication authentication,
                        HttpServletRequest request) {
        if (authentication == null || !authentication.isAuthenticated()) return "redirect:/login";
        CustomerOrder order = orders.findOrderForCustomer(orderId, authentication.getName());
        if (!"AWAITING_PAYMENT".equals(order.getStatus())) return "redirect:/orders";
        String payUrl = paymentService.createPaymentUrl(
                order, order.getPaymentMethod(), PaymentService.clientIp(request));
        return "redirect:" + payUrl;
    }

    private static String rawRequestData(HttpServletRequest request, Map<String, String> params) {
        if (request.getQueryString() != null && !request.getQueryString().isBlank()) {
            return request.getQueryString();
        }
        StringBuilder raw = new StringBuilder();
        params.forEach((key, value) -> {
            if (raw.length() > 0) raw.append('&');
            raw.append(key).append('=').append(value);
        });
        return raw.toString();
    }
}
