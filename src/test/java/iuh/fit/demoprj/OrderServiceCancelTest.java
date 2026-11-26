package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.OrderService;
import iuh.fit.demoprj.service.metrics.BusinessMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

class OrderServiceCancelTest {

    private ProductRepository productRepository;
    private CustomerOrderRepository orderRepository;
    private UserAccountRepository accountRepository;
    private OrderService orderService;

    private UserAccount customer;
    private Product product;
    private CustomerOrder order;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        orderRepository = mock(CustomerOrderRepository.class);
        accountRepository = mock(UserAccountRepository.class);
        orderService = new OrderService(productRepository, orderRepository, accountRepository, new BusinessMetrics(new SimpleMeterRegistry()));

        customer = new UserAccount("Khách hàng", "customer@example.com", "pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(customer, "id", 1L);

        product = new Product("Nồi chiên không dầu", BigDecimal.valueOf(1_500_000), 5, "Nồi chiên", new Category("Bếp"));
        ReflectionTestUtils.setField(product, "id", 100L);

        order = new CustomerOrder(customer, BigDecimal.valueOf(3_000_000), "Người nhận", "0912345678", "Địa chỉ", "COD", BigDecimal.ZERO, "token-123");
        ReflectionTestUtils.setField(order, "id", 50L);
        order.addItem(new OrderItem(product, 2, BigDecimal.valueOf(1_500_000)));

        when(orderRepository.findByIdAndCustomerEmailIgnoreCase(50L, "customer@example.com")).thenReturn(Optional.of(order));
    }

    @Test
    void cancelOrderWhenStatusIsNewRestoresStockAndSetsStatusCancelled() {
        assertEquals("NEW", order.getStatus());
        assertEquals(5, product.getStock());

        orderService.cancelOrder(50L, "customer@example.com");

        assertEquals("CANCELLED", order.getStatus());
        assertEquals(7, product.getStock()); // 5 + 2 restored
        verify(productRepository).save(product);
        verify(orderRepository).save(order);
    }

    @Test
    void cancelOrderWhenStatusIsNotNewThrowsIllegalStateException() {
        order.setStatus("CONFIRMED");

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                orderService.cancelOrder(50L, "customer@example.com"));

        assertTrue(ex.getMessage().contains("Chỉ có thể hủy đơn hàng khi đơn còn ở trạng thái Mới"));
        assertEquals(5, product.getStock());
        verify(productRepository, never()).save(any());
    }

    @Test
    void cancelOrderWhenNotFoundThrowsIllegalArgumentException() {
        when(orderRepository.findByIdAndCustomerEmailIgnoreCase(999L, "customer@example.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                orderService.cancelOrder(999L, "customer@example.com"));
    }
}
