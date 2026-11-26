package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.repository.*;
import iuh.fit.demoprj.service.metrics.BusinessMetrics;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final ProductRepository products;
    private final CustomerOrderRepository orders;
    private final UserAccountRepository accounts;
    private final BusinessMetrics metrics;

    public OrderService(ProductRepository products, CustomerOrderRepository orders,
                         UserAccountRepository accounts, BusinessMetrics metrics) {
        this.products = products;
        this.orders = orders;
        this.accounts = accounts;
        this.metrics = metrics;
    }

    @Transactional
    public CustomerOrder checkout(String email, Map<Long, Integer> cart,
                                  String recipientName, String recipientPhone,
                                  String shippingAddress, BigDecimal freeShippingThreshold,
                                  BigDecimal flatShippingFee,
                                  String checkoutToken) {
        return checkout(email, cart, recipientName, recipientPhone, shippingAddress,
                freeShippingThreshold, flatShippingFee, checkoutToken, "COD");
    }

    @Transactional
    public CustomerOrder checkout(String email, Map<Long, Integer> cart,
                                  String recipientName, String recipientPhone,
                                  String shippingAddress, BigDecimal freeShippingThreshold,
                                  BigDecimal flatShippingFee,
                                  String checkoutToken, String paymentMethod) {
        String method = paymentMethod == null ? "COD" : paymentMethod.trim().toUpperCase();
        if (!List.of("COD", "VNPAY").contains(method)) {
            throw new IllegalArgumentException("Phương thức thanh toán không hợp lệ.");
        }
        if (checkoutToken == null || checkoutToken.isBlank()) {
            throw new IllegalArgumentException("Phiên thanh toán không hợp lệ. Hãy thử lại.");
        }
        UserAccount customer = accounts.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        CustomerOrder existingOrder = orders.findByCheckoutToken(checkoutToken).orElse(null);
        if (existingOrder != null) {
            if (!existingOrder.getCustomer().getId().equals(customer.getId())) {
                throw new IllegalArgumentException("Phiên thanh toán không hợp lệ. Hãy thử lại.");
            }
            return existingOrder;
        }
        validateDeliveryDetails(recipientName, recipientPhone, shippingAddress,
                freeShippingThreshold, flatShippingFee);
        if (cart == null || cart.isEmpty()) throw new IllegalArgumentException("Giỏ hàng đang trống.");
        List<Product> selected = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        List<Map.Entry<Long, Integer>> orderedEntries = cart.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .toList();
        for (Map.Entry<Long, Integer> entry : orderedEntries) {
            if (entry.getValue() == null || entry.getValue() <= 0) {
                throw new IllegalArgumentException("Số lượng sản phẩm không hợp lệ.");
            }
            Product product = products.findForCheckoutByIdAndActiveTrue(entry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("Sản phẩm không tồn tại hoặc đã ngừng kinh doanh."));
            selected.add(product);
        }
        existingOrder = orders.findForCheckoutTokenByCheckoutToken(checkoutToken).orElse(null);
        if (existingOrder != null) {
            if (!existingOrder.getCustomer().getId().equals(customer.getId())) {
                throw new IllegalArgumentException("Phiên thanh toán không hợp lệ. Hãy thử lại.");
            }
            return existingOrder;
        }
        for (Product product : selected) {
            int quantity = cart.get(product.getId());
            if (product.getStock() < quantity) {
                throw new IllegalArgumentException("Sản phẩm " + product.getName()
                        + " chỉ còn " + product.getStock() + " sản phẩm, nhưng bạn đang đặt "
                        + quantity + ". Đơn hàng chưa được tạo; hãy giảm số lượng rồi thử lại.");
            }
            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        }
        BigDecimal shippingFee = total.compareTo(freeShippingThreshold) < 0
                ? flatShippingFee : BigDecimal.ZERO;
        CustomerOrder order = new CustomerOrder(customer, total.add(shippingFee),
                recipientName.trim(), normalizePhone(recipientPhone), shippingAddress.trim(),
                method, shippingFee, checkoutToken);
        if ("VNPAY".equals(method)) {
            // Đơn online chưa trả tiền: chờ IPN của cổng thanh toán xác nhận.
            order.setStatus("AWAITING_PAYMENT");
        }
        order.setPaymentStatus("UNPAID");
        for (Product product : selected) {
            int quantity = cart.get(product.getId());
            product.setStock(product.getStock() - quantity);
            order.addItem(new OrderItem(product, quantity, product.getPrice()));
        }
        CustomerOrder saved = orders.save(order);
        metrics.orderCreated(method);
        return saved;
    }

    private void validateDeliveryDetails(String recipientName, String recipientPhone,
                                         String shippingAddress, BigDecimal freeShippingThreshold,
                                         BigDecimal flatShippingFee) {
        if (recipientName == null || recipientName.isBlank() || recipientName.trim().length() > 120) {
            throw new IllegalArgumentException("Vui lòng nhập họ tên người nhận (tối đa 120 ký tự).");
        }
        String normalizedPhone = normalizePhone(recipientPhone);
        if (!normalizedPhone.matches("^(0\\d{9,10}|\\+84\\d{9,10})$")) {
            throw new IllegalArgumentException("Số điện thoại người nhận không hợp lệ.");
        }
        if (shippingAddress == null || shippingAddress.isBlank()
                || shippingAddress.trim().length() > 500) {
            throw new IllegalArgumentException("Vui lòng nhập địa chỉ giao hàng (tối đa 500 ký tự).");
        }
        if (freeShippingThreshold == null || freeShippingThreshold.signum() <= 0
                || flatShippingFee == null || flatShippingFee.signum() < 0) {
            throw new IllegalArgumentException("Phí vận chuyển chưa được cấu hình hợp lệ.");
        }
    }

    private String normalizePhone(String phone) {
        return phone == null ? "" : phone.replaceAll("[\\s().-]", "");
    }

    public List<CustomerOrder> findByCustomer(String email) {
        UserAccount customer = accounts.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        return orders.findByCustomerIdOrderByCreatedAtDesc(customer.getId());
    }

    @Transactional(readOnly = true)
    public List<CustomerOrder> findRecentOrdersForCustomer(String email) {
        UserAccount customer = accounts.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        return orders.findTop10ByCustomerIdOrderByCreatedAtDesc(customer.getId());
    }

    public List<CustomerOrder> findAll() {
        return orders.findAll();
    }

    public CustomerOrder findOrderForCustomer(Long id, String email) {
        return orders.findByIdAndCustomerEmailIgnoreCase(id, email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
    }

    @Transactional
    public void cancelOrder(Long id, String email) {
        CustomerOrder order = findOrderForCustomer(id, email);
        if (!"NEW".equalsIgnoreCase(order.getStatus())
                && !"AWAITING_PAYMENT".equalsIgnoreCase(order.getStatus())) {
            throw new IllegalStateException("Chỉ có thể hủy đơn hàng khi đơn còn ở trạng thái Mới hoặc Chờ thanh toán.");
        }
        for (OrderItem item : order.getItems()) {
            Product product = item.getProduct();
            if (product != null) {
                product.setStock(product.getStock() + item.getQuantity());
                products.save(product);
            }
        }
        order.setStatus("CANCELLED");
        orders.save(order);
    }
}
