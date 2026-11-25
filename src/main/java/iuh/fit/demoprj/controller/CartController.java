package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.model.entity.CustomerAddress;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.service.AccountService;
import iuh.fit.demoprj.service.MailService;
import iuh.fit.demoprj.service.CatalogService;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.service.PaymentService;
import iuh.fit.demoprj.tracking.model.EventSource;
import iuh.fit.demoprj.tracking.model.EventType;
import iuh.fit.demoprj.tracking.service.TrackingContext;
import iuh.fit.demoprj.tracking.service.TrackingContextFactory;
import iuh.fit.demoprj.tracking.service.TrackingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CartController {
    private static final String CART = "cart";
    private static final String CHECKOUT_TOKEN = "checkoutToken";
    private final CatalogService catalog;
    private final OrderService orders;
    private final TrackingService tracking;
    private final TrackingContextFactory trackingContextFactory;
    private final AccountService accountService;
    private final MailService mailService;
    private final PaymentService paymentService;

    @Value("${homegear.shipping.free-threshold:500000}")
    private BigDecimal freeShippingThreshold;

    @Value("${homegear.shipping.flat-fee:30000}")
    private BigDecimal shippingFlatFee;

    @Value("${homegear.store.payment.cod-enabled:false}")
    private boolean codEnabled;

    public CartController(CatalogService catalog, OrderService orders,
                          TrackingService tracking, TrackingContextFactory trackingContextFactory) {
        this(catalog, orders, tracking, trackingContextFactory, null, null, null);
    }

    @Autowired
    public CartController(CatalogService catalog, OrderService orders,
                          TrackingService tracking, TrackingContextFactory trackingContextFactory,
                          AccountService accountService, MailService mailService,
                          PaymentService paymentService) {
        this.catalog = catalog;
        this.orders = orders;
        this.tracking = tracking;
        this.trackingContextFactory = trackingContextFactory;
        this.accountService = accountService;
        this.mailService = mailService;
        this.paymentService = paymentService;
    }

    /** VNPay khả dụng khi cờ đã bật và đã cấu hình đủ key. */
    private boolean vnpayEnabled() {
        return paymentService != null && paymentService.isVnpayAvailable();
    }

    @SuppressWarnings("unchecked")
    private Map<Long, Integer> cart(HttpSession session) {
        return (Map<Long, Integer>) session.getAttribute(CART);
    }

    @PostMapping("/cart/add/{id}")
    public String add(@PathVariable Long id, @RequestParam(defaultValue = "1") int quantity,
                      @RequestParam(defaultValue = "cart") String intent,
                      HttpSession session, RedirectAttributes redirectAttributes,
                      Authentication authentication, HttpServletRequest request) {
        boolean returnToDetail = "detail".equals(intent);
        if (!returnToDetail && !"cart".equals(intent)) {
            throw new IllegalArgumentException("Thao tác giỏ hàng không hợp lệ.");
        }
        Product product;
        try {
            product = catalog.getActiveProduct(id);
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("cartError", ex.getMessage());
            return "redirect:/products";
        }
        Map<Long, Integer> cart = cart(session);
        if (cart == null) cart = new LinkedHashMap<>();
        int current = cart.getOrDefault(id, 0);
        if (quantity <= 0) {
            redirectAttributes.addFlashAttribute("cartError", "Số lượng phải lớn hơn 0.");
            return returnToDetail ? "redirect:" + product.getCanonicalPath() : "redirect:/cart";
        }
        long next = (long) current + quantity;
        if (next > product.getStock()) {
            redirectAttributes.addFlashAttribute("cartError",
                    "Chỉ còn " + product.getStock() + " sản phẩm trong kho.");
            return returnToDetail ? "redirect:" + product.getCanonicalPath() : "redirect:/cart";
        }
        cart.put(id, (int) next);
        session.setAttribute(CART, cart);
        TrackingContext trackingContext = trackingContextFactory.create(
                authentication, session.getId(), request.getHeader("User-Agent"));
        tracking.record(id, EventType.ADD_TO_CART,
                returnToDetail ? EventSource.DETAIL : EventSource.LISTING, trackingContext);
        redirectAttributes.addFlashAttribute("cartSuccess", "Đã thêm sản phẩm vào giỏ hàng.");
        if (returnToDetail) {
            return "redirect:" + product.getCanonicalPath();
        }
        return "redirect:/cart";
    }

    @GetMapping("/cart")
    public String view(HttpSession session, Model model) {
        addCartSummary(session, model);
        return "cart";
    }

    @PostMapping("/cart/update")
    public String update(@RequestParam Long productId, @RequestParam int quantity,
                         HttpSession session, RedirectAttributes redirectAttributes) {
        Map<Long, Integer> cart = cart(session);
        try {
            if (cart != null) {
                Product product = catalog.getActiveProduct(productId);
                if (quantity <= 0) cart.remove(productId);
                else if (quantity <= product.getStock()) cart.put(productId, quantity);
                else throw new IllegalArgumentException("Sản phẩm " + product.getName()
                        + " chỉ còn " + product.getStock() + " sản phẩm. "
                        + "Số lượng trong giỏ chưa thay đổi.");
                session.setAttribute(CART, cart);
            }
            redirectAttributes.addFlashAttribute("cartSuccess",
                    quantity <= 0 ? "Đã xóa sản phẩm khỏi giỏ hàng." : "Đã cập nhật giỏ hàng.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("cartError", ex.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/cart/remove/{id}")
    public String remove(@PathVariable Long id, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        Map<Long, Integer> cart = cart(session);
        if (cart != null && cart.remove(id) != null) {
            session.setAttribute(CART, cart);
            redirectAttributes.addFlashAttribute("cartSuccess", "Đã xóa sản phẩm khỏi giỏ hàng.");
        }
        return "redirect:/cart";
    }

    public String checkoutPage(HttpSession session, Model model) {
        return checkoutPage(session, null, model);
    }

    @GetMapping("/checkout")
    public String checkoutPage(HttpSession session, Authentication authentication, Model model) {
        if (cart(session) == null || cart(session).isEmpty()) return "redirect:/cart";
        String checkoutToken = (String) session.getAttribute(CHECKOUT_TOKEN);
        if (checkoutToken == null || checkoutToken.isBlank()) {
            checkoutToken = UUID.randomUUID().toString();
            session.setAttribute(CHECKOUT_TOKEN, checkoutToken);
        }
        model.addAttribute("checkoutToken", checkoutToken);

        String recipientName = "";
        String recipientPhone = "";
        String shippingAddress = "";
        List<CustomerAddress> savedAddresses = List.of();

        if (authentication != null && authentication.isAuthenticated() && accountService != null) {
            try {
                UserAccount user = accountService.getByEmail(authentication.getName());
                savedAddresses = accountService.getAddresses(authentication.getName());
                Optional<CustomerAddress> defaultAddr = accountService.getDefaultAddress(authentication.getName());
                if (defaultAddr.isPresent()) {
                    CustomerAddress addr = defaultAddr.get();
                    recipientName = addr.getRecipientName();
                    recipientPhone = addr.getPhone();
                    shippingAddress = addr.getAddressDetail();
                } else {
                    recipientName = user.getFullName() != null ? user.getFullName() : "";
                    recipientPhone = user.getPhone() != null ? user.getPhone() : "";
                    shippingAddress = user.getAddress() != null ? user.getAddress() : "";
                }
            } catch (Exception ignored) {
            }
        }

        model.addAttribute("savedAddresses", savedAddresses);
        model.addAttribute("recipientName", recipientName);
        model.addAttribute("recipientPhone", recipientPhone);
        model.addAttribute("shippingAddress", shippingAddress);
        model.addAttribute("codEnabled", codEnabled);
        model.addAttribute("vnpayEnabled", vnpayEnabled());
        if (!codEnabled && !vnpayEnabled()) {
            model.addAttribute("error", "Thanh toán đang tạm ngưng vì cửa hàng chưa bật phương thức khả dụng.");
        }
        List<CartLine> lines = addCartSummary(session, model);
        if (lines.isEmpty()) {
            // Every item was pruned (hidden or deleted since it was added):
            // there is nothing left to check out.
            return "redirect:/cart";
        }
        return "checkout";
    }

    public String checkout(String checkoutToken, String recipientName, String recipientPhone,
                           String shippingAddress, HttpSession session,
                           Authentication authentication, Model model) {
        return checkout(checkoutToken, recipientName, recipientPhone, shippingAddress, false, "COD", session, authentication, model, null, null);
    }

    @PostMapping("/checkout")
    public String checkout(@RequestParam String checkoutToken,
                           @RequestParam String recipientName,
                           @RequestParam String recipientPhone,
                           @RequestParam String shippingAddress,
                           @RequestParam(required = false, defaultValue = "false") boolean saveAddress,
                           @RequestParam(required = false, defaultValue = "COD") String paymentMethod,
                           HttpSession session, Authentication authentication, Model model,
                           RedirectAttributes redirectAttributes, HttpServletRequest request) {
        if (authentication == null || !authentication.isAuthenticated()) return "redirect:/login";
        if (!checkoutToken.equals(session.getAttribute(CHECKOUT_TOKEN))) {
            model.addAttribute("error", "Phiên thanh toán đã hết hạn. Vui lòng kiểm tra lại giỏ hàng.");
            String activeToken = UUID.randomUUID().toString();
            session.setAttribute(CHECKOUT_TOKEN, activeToken);
            model.addAttribute("checkoutToken", activeToken);
            model.addAttribute("recipientName", "");
            model.addAttribute("recipientPhone", "");
            model.addAttribute("shippingAddress", "");
            model.addAttribute("savedAddresses", accountService != null ? accountService.getAddresses(authentication.getName()) : List.of());
            model.addAttribute("codEnabled", codEnabled);
            model.addAttribute("vnpayEnabled", vnpayEnabled());
            addCartSummary(session, model);
            return "checkout";
        }
        Map<Long, Integer> cart = cart(session);
        try {
            if ("VNPAY".equals(paymentMethod) && !vnpayEnabled()) {
                throw new IllegalArgumentException("Thanh toán VNPay hiện không khả dụng. Vui lòng chọn COD hoặc thử lại sau.");
            }
            if ("COD".equals(paymentMethod) && !codEnabled) {
                throw new IllegalArgumentException("Thanh toán khi nhận hàng hiện không khả dụng.");
            }
            var order = orders.checkout(authentication.getName(), cart, recipientName,
                    recipientPhone, shippingAddress, freeShippingThreshold,
                    shippingFlatFee, checkoutToken, paymentMethod);
            if (checkoutToken.equals(session.getAttribute(CHECKOUT_TOKEN))) {
                session.removeAttribute(CART);
                session.removeAttribute(CHECKOUT_TOKEN);
            }
            if (saveAddress && accountService != null) {
                try {
                    accountService.addAddress(authentication.getName(), recipientName, recipientPhone, shippingAddress, false);
                } catch (Exception ignored) {
                }
            }
            // Đơn online: chưa gửi mail xác nhận — mail chỉ gửi khi IPN báo trả thành công.
            // Dùng paymentMethod đã lưu trên đơn (source of truth khi submit trùng token).
            if ("VNPAY".equals(order.getPaymentMethod())) {
                String payUrl = paymentService.createPaymentUrl(
                        order, "VNPAY", PaymentService.clientIp(request));
                return "redirect:" + payUrl;
            }
            // The order is saved; a mail failure must not fail the checkout.
            boolean emailSent = false;
            if (mailService != null) {
                try {
                    emailSent = mailService.sendOrderConfirmation(order);
                } catch (Exception ignored) {
                }
            }
            if (redirectAttributes != null) {
                redirectAttributes.addFlashAttribute("emailSent", emailSent);
            }
            return "redirect:/checkout/success/" + order.getId();
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            model.addAttribute("recipientName", recipientName);
            model.addAttribute("recipientPhone", recipientPhone);
            model.addAttribute("shippingAddress", shippingAddress);
            model.addAttribute("checkoutToken", checkoutToken);
            model.addAttribute("codEnabled", codEnabled);
            model.addAttribute("vnpayEnabled", vnpayEnabled());
            model.addAttribute("savedAddresses", accountService != null ? accountService.getAddresses(authentication.getName()) : List.of());
            addCartSummary(session, model);
            return "checkout";
        }
    }

    @GetMapping("/checkout/success/{id}")
    public String checkoutSuccess(@PathVariable Long id, Authentication authentication, Model model) {
        if (authentication == null || !authentication.isAuthenticated()) return "redirect:/login";
        try {
            model.addAttribute("order", orders.findOrderForCustomer(id, authentication.getName()));
            return "checkout-success";
        } catch (IllegalArgumentException ex) {
            return "redirect:/orders";
        }
    }

    private List<CartLine> addCartSummary(HttpSession session, Model model) {
        Map<Long, Integer> cart = cart(session);
        List<CartLine> lines = new ArrayList<>();
        int removedCount = 0;
        if (cart != null && !cart.isEmpty()) {
            // Only products still on sale belong in the cart. A product that
            // was hidden or deleted after it was added must not render as a
            // stale line (and a deleted one must not fail the whole page by
            // throwing here): drop it from the session cart instead.
            Map<Long, Product> activeById = new HashMap<>();
            for (Product product : catalog.findActiveProductsByIds(new ArrayList<>(cart.keySet()))) {
                activeById.put(product.getId(), product);
            }
            Iterator<Map.Entry<Long, Integer>> it = cart.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Long, Integer> entry = it.next();
                Product product = activeById.get(entry.getKey());
                if (product == null) {
                    it.remove();
                    removedCount++;
                } else {
                    lines.add(new CartLine(product, entry.getValue(),
                            product.getPrice().multiply(BigDecimal.valueOf(entry.getValue()))));
                }
            }
            if (removedCount > 0) {
                session.setAttribute(CART, cart);
            }
        }
        BigDecimal subtotal = lines.stream().map(CartLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal shippingFee = calculateShippingFee(subtotal);
        model.addAttribute("cartLines", lines);
        model.addAttribute("subtotal", subtotal);
        model.addAttribute("shippingFee", shippingFee);
        model.addAttribute("orderTotal", subtotal.add(shippingFee));
        model.addAttribute("freeShippingThreshold", freeShippingThreshold);
        model.addAttribute("codEnabled", codEnabled);
        if (removedCount > 0) {
            model.addAttribute("cartNotice", "Đã xóa " + removedCount
                    + " sản phẩm khỏi giỏ hàng vì sản phẩm đã ngừng kinh doanh hoặc không còn tồn tại.");
        }
        return lines;
    }

    private BigDecimal calculateShippingFee(BigDecimal subtotal) {
        if (freeShippingThreshold == null || freeShippingThreshold.signum() <= 0
                || shippingFlatFee == null || shippingFlatFee.signum() < 0) {
            throw new IllegalStateException("Chưa cấu hình đầy đủ phí vận chuyển.");
        }
        return subtotal.compareTo(freeShippingThreshold) < 0 ? shippingFlatFee : BigDecimal.ZERO;
    }

    public record CartLine(Product product, int quantity, BigDecimal lineTotal) {
    }
}
