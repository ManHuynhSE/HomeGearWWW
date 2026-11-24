package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.OrderItemRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.AdminService;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AdminOrderStatusTest {

    private CustomerOrderRepository orderRepository;
    private ProductRepository productRepository;
    private AdminService adminService;

    private Product product;
    private CustomerOrder order;

    @BeforeEach
    void setUp() {
        UserAccountRepository accountRepository = mock(UserAccountRepository.class);
        orderRepository = mock(CustomerOrderRepository.class);
        OrderItemRepository orderItemRepository = mock(OrderItemRepository.class);
        productRepository = mock(ProductRepository.class);
        adminService = new AdminService(accountRepository, orderRepository,
                orderItemRepository, productRepository, mock(PasswordEncoder.class));

        UserAccount customer = new UserAccount("Khách hàng", "customer@example.com", "pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(customer, "id", 1L);

        product = new Product("Nồi chiên không dầu", BigDecimal.valueOf(1_500_000), 5, "Nồi chiên", new Category("Bếp"));
        ReflectionTestUtils.setField(product, "id", 100L);

        order = new CustomerOrder(customer, BigDecimal.valueOf(3_000_000), "Người nhận", "0912345678",
                "Địa chỉ", "COD", BigDecimal.ZERO, "token-123");
        ReflectionTestUtils.setField(order, "id", 50L);
        order.addItem(new OrderItem(product, 2, BigDecimal.valueOf(1_500_000)));

        when(orderRepository.findById(50L)).thenReturn(Optional.of(order));
    }

    @Test
    void newToConfirmedSucceedsWithoutRestoringStock() {
        adminService.updateOrderStatus(50L, "CONFIRMED");

        assertEquals("CONFIRMED", order.getStatus());
        assertEquals(5, product.getStock());
        verify(productRepository, never()).save(any());
        verify(orderRepository).save(order);
    }

    @Test
    void newToCancelledRestoresStock() {
        adminService.updateOrderStatus(50L, "CANCELLED");

        assertEquals("CANCELLED", order.getStatus());
        assertEquals(7, product.getStock()); // 5 + 2 restored
        verify(productRepository).save(product);
        verify(orderRepository).save(order);
    }

    @Test
    void confirmedToShippingAndShippingToCompletedSucceed() {
        order.setStatus("CONFIRMED");
        adminService.updateOrderStatus(50L, "SHIPPING");
        assertEquals("SHIPPING", order.getStatus());

        adminService.updateOrderStatus(50L, "COMPLETED");
        assertEquals("COMPLETED", order.getStatus());
        assertEquals(5, product.getStock());
        verify(productRepository, never()).save(any());
    }

    @Test
    void shippingToCancelledRestoresStock() {
        order.setStatus("SHIPPING");
        adminService.updateOrderStatus(50L, "CANCELLED");

        assertEquals("CANCELLED", order.getStatus());
        assertEquals(7, product.getStock());
        verify(productRepository).save(product);
    }

    @Test
    void newToCompletedThrowsIllegalStateAndChangesNothing() {
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                adminService.updateOrderStatus(50L, "COMPLETED"));

        assertTrue(ex.getMessage().contains("Không thể chuyển"));
        assertEquals("NEW", order.getStatus());
        assertEquals(5, product.getStock());
        verify(productRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void completedToCancelledThrowsIllegalStateAndDoesNotRestoreStock() {
        order.setStatus("COMPLETED");

        assertThrows(IllegalStateException.class, () ->
                adminService.updateOrderStatus(50L, "CANCELLED"));

        assertEquals("COMPLETED", order.getStatus());
        assertEquals(5, product.getStock());
        verify(productRepository, never()).save(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelledToConfirmedThrowsIllegalState() {
        order.setStatus("CANCELLED");

        assertThrows(IllegalStateException.class, () ->
                adminService.updateOrderStatus(50L, "CONFIRMED"));

        assertEquals("CANCELLED", order.getStatus());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void unknownStatusThrowsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () ->
                adminService.updateOrderStatus(50L, "BOGUS"));

        assertEquals("NEW", order.getStatus());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void sameStatusIsNoop() {
        adminService.updateOrderStatus(50L, "NEW");

        assertEquals("NEW", order.getStatus());
        verify(orderRepository, never()).save(any());
        verify(productRepository, never()).save(any());
    }
}
