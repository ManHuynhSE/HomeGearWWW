package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.OrderItem;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.OrderStatusLabels;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.OrderItemRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DateTimeException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {
    private static final List<String> ORDER_STATUSES =
            List.of("NEW", "AWAITING_PAYMENT", "CONFIRMED", "SHIPPING", "COMPLETED", "CANCELLED");

    // Allowed status transitions. COMPLETED and CANCELLED are terminal: no
    // order may leave them, and a cancelled order can never become active
    // again (which would otherwise restore stock twice or resurrect it).
    private static final Map<String, List<String>> ALLOWED_ORDER_TRANSITIONS = Map.of(
            "NEW", List.of("CONFIRMED", "CANCELLED"),
            "AWAITING_PAYMENT", List.of("NEW", "CANCELLED"),
            "CONFIRMED", List.of("SHIPPING", "CANCELLED"),
            "SHIPPING", List.of("COMPLETED", "CANCELLED"),
            "COMPLETED", List.of(),
            "CANCELLED", List.of());

    private final UserAccountRepository accounts;
    private final CustomerOrderRepository orders;
    private final OrderItemRepository orderItems;
    private final ProductRepository products;
    private final PasswordEncoder passwordEncoder;

    public AdminService(UserAccountRepository accounts, CustomerOrderRepository orders,
                        OrderItemRepository orderItems, ProductRepository products,
                        PasswordEncoder passwordEncoder) {
        this.accounts = accounts;
        this.orders = orders;
        this.orderItems = orderItems;
        this.products = products;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UserAccount> findCustomers() {
        return accounts.findByRoleOrderByIdDesc(Role.CUSTOMER);
    }

    public List<UserAccount> searchCustomers(String keyword) {
        List<UserAccount> customers = findCustomers();
        if (keyword == null || keyword.isBlank()) return customers;
        String normalized = keyword.trim().toLowerCase(Locale.ROOT);
        return customers.stream()
                .filter(customer -> customer.getFullName().toLowerCase(Locale.ROOT).contains(normalized)
                        || customer.getEmail().toLowerCase(Locale.ROOT).contains(normalized))
                .toList();
    }

    public List<CustomerOrder> searchOrders(String keyword, String status) {
        return searchOrders(keyword, status, null, null);
    }

    public List<CustomerOrder> searchOrders(String keyword, String status, LocalDate fromDate, LocalDate toDate) {
        List<CustomerOrder> allOrders = orders.findAll();
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String normalizedStatus = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        LocalDateTime fromTime = fromDate != null ? fromDate.atStartOfDay() : null;
        LocalDateTime toTime = toDate != null ? toDate.plusDays(1).atStartOfDay() : null;

        return allOrders.stream()
                .filter(order -> normalizedStatus.isBlank() || order.getStatus().equals(normalizedStatus))
                .filter(order -> normalizedKeyword.isBlank()
                        || (order.getCustomer() != null && order.getCustomer().getEmail().toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                        || (order.getCustomer() != null && order.getCustomer().getFullName() != null && order.getCustomer().getFullName().toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                        || (order.getRecipientName() != null && order.getRecipientName().toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                        || (order.getRecipientPhone() != null && order.getRecipientPhone().contains(normalizedKeyword))
                        || String.valueOf(order.getId()).equals(normalizedKeyword))
                .filter(order -> fromTime == null || !order.getCreatedAt().isBefore(fromTime))
                .filter(order -> toTime == null || order.getCreatedAt().isBefore(toTime))
                .toList();
    }

    public UserAccount getCustomer(Long id) {
        UserAccount account = accounts.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản."));
        if (account.getRole() != Role.CUSTOMER) {
            throw new IllegalArgumentException("Chỉ được quản lý tài khoản Customer.");
        }
        return account;
    }

    @Transactional
    public void updateCustomer(Long id, String fullName, String email, String password) {
        UserAccount account = getCustomer(id);
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        if (fullName == null || fullName.isBlank() || normalizedEmail.isBlank()) {
            throw new IllegalArgumentException("Họ tên và email không được để trống.");
        }
        accounts.findByEmailIgnoreCase(normalizedEmail).ifPresent(existing -> {
            if (!existing.getId().equals(id)) {
                throw new IllegalArgumentException("Email đã được sử dụng.");
            }
        });
        account.setFullName(fullName.trim());
        account.setEmail(normalizedEmail);
        if (password != null && !password.isBlank()) {
            if (password.length() < 8) {
                throw new IllegalArgumentException("Mật khẩu mới tối thiểu 8 ký tự.");
            }
            account.setPassword(passwordEncoder.encode(password));
        }
        accounts.save(account);
    }

    @Transactional
    public void deleteCustomer(Long id) {
        getCustomer(id);
        if (orders.existsByCustomerId(id)) {
            throw new IllegalArgumentException("Tài khoản đã có đơn hàng, không thể xóa.");
        }
        accounts.deleteById(id);
    }

    public CustomerOrder getOrder(Long id) {
        return orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng."));
    }

    @Transactional
    public void updateOrderStatus(Long id, String status) {
        if (status == null || !ORDER_STATUSES.contains(status)) {
            throw new IllegalArgumentException("Trạng thái đơn hàng không hợp lệ.");
        }
        CustomerOrder order = getOrder(id);
        String currentStatus = order.getStatus();
        if (status.equals(currentStatus)) {
            return; // Already in the requested status: nothing to do.
        }
        List<String> allowed = ALLOWED_ORDER_TRANSITIONS.getOrDefault(currentStatus, List.of());
        if (!allowed.contains(status)) {
            throw new IllegalStateException("Không thể chuyển đơn hàng từ trạng thái "
                    + OrderStatusLabels.label(currentStatus) + " sang "
                    + OrderStatusLabels.label(status) + ".");
        }
        if ("CANCELLED".equals(status)) {
            // Stock was decremented at checkout, so cancelling must give it
            // back — the same rule as a customer cancelling a NEW order.
            restoreStock(order);
        }
        order.setStatus(status);
        orders.save(order);
    }

    private void restoreStock(CustomerOrder order) {
        for (OrderItem item : order.getItems()) {
            Product product = item.getProduct();
            if (product != null) {
                product.setStock(product.getStock() + item.getQuantity());
                products.save(product);
            }
        }
    }

    public List<String> getOrderStatuses() {
        return ORDER_STATUSES;
    }

    public BigDecimal calculateRevenue(List<CustomerOrder> allOrders) {
        return allOrders.stream()
                .filter(order -> "COMPLETED".equals(order.getStatus()))
                .map(CustomerOrder::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal calculateRevenue(LocalDate fromDate, LocalDate toDate) {
        DateRange range = dateRange(fromDate, toDate);
        return orders.sumCompletedRevenueBetween(range.from(), range.to());
    }

    public List<ProductSales> getTopSellingProducts(LocalDate fromDate, LocalDate toDate, int limit) {
        if (limit < 1 || limit > 10) {
            throw new IllegalArgumentException("Giới hạn sản phẩm phải từ 1 đến 10.");
        }
        DateRange range = dateRange(fromDate, toDate);
        return orderItems.findTopSellingProducts(range.from(), range.to(), PageRequest.of(0, limit))
                .stream()
                .map(sale -> new ProductSales(sale.getProduct(), sale.getUnitsSold()))
                .toList();
    }

    public OrdersSummary getOrdersSummary(LocalDate fromDate, LocalDate toDate) {
        DateRange range = dateRange(fromDate, toDate);
        List<CustomerOrderRepository.OrderStatusAggregate> aggregates =
                orders.summarizeOrdersBetween(range.from(), range.to());
        Map<String, Long> counts = new LinkedHashMap<>();
        ORDER_STATUSES.forEach(status -> counts.put(status, 0L));
        long totalOrders = 0;
        BigDecimal nonCancelledOrderValue = BigDecimal.ZERO;
        BigDecimal completedRevenue = BigDecimal.ZERO;
        for (CustomerOrderRepository.OrderStatusAggregate aggregate : aggregates) {
            long count = aggregate.getOrderCount();
            BigDecimal statusTotal = aggregate.getTotal();
            counts.put(aggregate.getStatus(), count);
            totalOrders += count;
            if (!"CANCELLED".equals(aggregate.getStatus())) {
                nonCancelledOrderValue = nonCancelledOrderValue.add(statusTotal);
            }
            if ("COMPLETED".equals(aggregate.getStatus())) {
                completedRevenue = completedRevenue.add(statusTotal);
            }
        }
        return new OrdersSummary(fromDate, toDate, totalOrders, Map.copyOf(counts),
                nonCancelledOrderValue, completedRevenue);
    }

    private DateRange dateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null || toDate == null || toDate.isBefore(fromDate)) {
            throw new IllegalArgumentException("Khoảng ngày không hợp lệ.");
        }
        try {
            return new DateRange(fromDate.atStartOfDay(), toDate.plusDays(1).atStartOfDay());
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Ngày kết thúc không hợp lệ.", exception);
        }
    }

    public List<DailyRevenuePoint> getDailyRevenueChart(int days) {
        if (days <= 0) days = 7;
        LocalDate today = LocalDate.now();
        List<DailyRevenuePoint> points = new java.util.ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            LocalDateTime start = d.atStartOfDay();
            LocalDateTime end = d.plusDays(1).atStartOfDay();
            BigDecimal rev = orders.sumCompletedRevenueBetween(start, end);
            if (rev == null) rev = BigDecimal.ZERO;
            long count = orders.summarizeOrdersBetween(start, end).stream()
                    .mapToLong(CustomerOrderRepository.OrderStatusAggregate::getOrderCount)
                    .sum();
            String label = d.getDayOfMonth() + "/" + d.getMonthValue();
            points.add(new DailyRevenuePoint(d, label, rev, count));
        }
        return points;
    }

    public byte[] exportOrdersCsv(List<CustomerOrder> orderList) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // UTF-8 BOM for Excel
        sb.append("Mã đơn,Khách hàng,Người nhận,Điện thoại,Địa chỉ giao hàng,Ngày đặt,Tổng tiền (VNĐ),Phương thức thanh toán,Trạng thái đơn hàng\n");
        for (CustomerOrder o : orderList) {
            String customerName = o.getCustomer() != null ? o.getCustomer().getFullName() : "";
            String recipient = o.getRecipientName() != null ? o.getRecipientName() : customerName;
            String email = o.getCustomer() != null ? o.getCustomer().getEmail() : "";
            String phone = o.getRecipientPhone() != null ? o.getRecipientPhone() : (o.getCustomer() != null && o.getCustomer().getPhone() != null ? o.getCustomer().getPhone() : "");
            String address = o.getShippingAddress() != null ? o.getShippingAddress() : "";
            String date = o.getCreatedAt() != null ? o.getCreatedAt().toString() : "";
            String total = o.getTotal() != null ? o.getTotal().toPlainString() : "0";
            String paymentMethod = o.getPaymentMethod() != null ? o.getPaymentMethod() : "COD";
            String status = o.getStatus() != null ? o.getStatus() : "";

            sb.append(escapeCsv(String.valueOf(o.getId()))).append(",")
              .append(escapeCsv(customerName + " (" + email + ")")).append(",")
              .append(escapeCsv(recipient)).append(",")
              .append(escapeCsv(phone)).append(",")
              .append(escapeCsv(address)).append(",")
              .append(escapeCsv(date)).append(",")
              .append(escapeCsv(total)).append(",")
              .append(escapeCsv(paymentMethod)).append(",")
              .append(escapeCsv(status)).append("\n");
        }
        return sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    public record DailyRevenuePoint(LocalDate date, String label, BigDecimal revenue, long orderCount) {
    }

    public record ProductSales(iuh.fit.demoprj.model.entity.Product product, long unitsSold) {
    }

    public record OrdersSummary(LocalDate fromDate, LocalDate toDate, long totalOrders,
                                Map<String, Long> ordersByStatus,
                                BigDecimal nonCancelledOrderValue,
                                BigDecimal completedRevenue) {
    }

    private record DateRange(LocalDateTime from, LocalDateTime to) {
    }
}
