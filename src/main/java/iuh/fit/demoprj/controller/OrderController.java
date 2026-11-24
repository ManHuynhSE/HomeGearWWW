package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.service.ProductImageService;
import java.util.HashSet;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class OrderController {
    private final OrderService orders;
    private final ProductImageService productImages;

    public OrderController(OrderService orders, ProductImageService productImages) {
        this.orders = orders;
        this.productImages = productImages;
    }

    @GetMapping("/orders")
    public String orders(Authentication authentication, Model model) {
        model.addAttribute("orders", orders.findByCustomer(authentication.getName()));
        return "orders";
    }

    @GetMapping("/orders/{id}")
    public String orderDetail(@PathVariable Long id, Authentication authentication, Model model, RedirectAttributes redirectAttributes) {
        try {
            CustomerOrder order = orders.findOrderForCustomer(id, authentication.getName());
            model.addAttribute("order", order);
            Set<Long> ids = new HashSet<>();
            order.getItems().forEach(item -> {
                if (item.getProduct() != null && item.getProduct().getId() != null) {
                    ids.add(item.getProduct().getId());
                }
            });
            model.addAttribute("productImages", productImages.primaryImages(ids));
            return "order-detail";
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/orders";
        }
    }

    @PostMapping("/orders/{id}/cancel")
    public String cancelOrder(@PathVariable Long id, Authentication authentication, RedirectAttributes redirectAttributes) {
        try {
            orders.cancelOrder(id, authentication.getName());
            redirectAttributes.addFlashAttribute("successMessage", "Đã hủy đơn hàng #" + id + " thành công. Số lượng sản phẩm đã được hoàn trả về kho hàng.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/orders/" + id;
    }
}
