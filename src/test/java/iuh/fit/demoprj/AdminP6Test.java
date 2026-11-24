package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.CustomerOrder;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.UserAccount;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.CategoryRepository;
import iuh.fit.demoprj.repository.CustomerOrderRepository;
import iuh.fit.demoprj.repository.OrderItemRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.repository.UserAccountRepository;
import iuh.fit.demoprj.service.AdminService;
import iuh.fit.demoprj.service.CatalogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

class AdminP6Test {

    private ProductRepository productRepo;
    private CategoryRepository categoryRepo;
    private OrderItemRepository orderItemRepo;
    private ApplicationEventPublisher eventPublisher;
    private CatalogService catalogService;

    private UserAccountRepository accountRepo;
    private CustomerOrderRepository orderRepo;
    private PasswordEncoder passwordEncoder;
    private AdminService adminService;

    private Category category;
    private Product p1, p2, p3;
    private UserAccount customer;
    private CustomerOrder order1, order2;

    @BeforeEach
    void setUp() {
        productRepo = mock(ProductRepository.class);
        categoryRepo = mock(CategoryRepository.class);
        orderItemRepo = mock(OrderItemRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        catalogService = new CatalogService(productRepo, categoryRepo, orderItemRepo, eventPublisher);

        accountRepo = mock(UserAccountRepository.class);
        orderRepo = mock(CustomerOrderRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        adminService = new AdminService(accountRepo, orderRepo, orderItemRepo, productRepo, passwordEncoder);

        category = new Category("Nhà bếp");
        ReflectionTestUtils.setField(category, "id", 10L);

        p1 = new Product("Nồi chiên", BigDecimal.valueOf(1000000), 10, "Mô tả", category);
        ReflectionTestUtils.setField(p1, "id", 1L);

        p2 = new Product("Nồi cơm", BigDecimal.valueOf(500000), 3, "Mô tả", category);
        ReflectionTestUtils.setField(p2, "id", 2L);

        p3 = new Product("Máy xay", BigDecimal.valueOf(300000), 0, "Mô tả", category);
        ReflectionTestUtils.setField(p3, "id", 3L);

        customer = new UserAccount("Nguyễn Văn An", "an@example.com", "pass", Role.CUSTOMER);
        ReflectionTestUtils.setField(customer, "id", 100L);

        order1 = new CustomerOrder(customer, BigDecimal.valueOf(1000000));
        ReflectionTestUtils.setField(order1, "id", 201L);
        ReflectionTestUtils.setField(order1, "createdAt", LocalDateTime.now().minusDays(2));
        ReflectionTestUtils.setField(order1, "status", "COMPLETED");
        ReflectionTestUtils.setField(order1, "recipientName", "Trần Thị B");
        ReflectionTestUtils.setField(order1, "recipientPhone", "0988776655");
        ReflectionTestUtils.setField(order1, "shippingAddress", "123 Lê Lợi, TP.HCM");

        order2 = new CustomerOrder(customer, BigDecimal.valueOf(500000));
        ReflectionTestUtils.setField(order2, "id", 202L);
        ReflectionTestUtils.setField(order2, "createdAt", LocalDateTime.now().minusDays(10));
        ReflectionTestUtils.setField(order2, "status", "NEW");
    }

    @Test
    void testCatalogSearchWithStockFilter() {
        when(productRepo.findAll()).thenReturn(List.of(p1, p2, p3));

        List<Product> lowStock = catalogService.search(null, "low", null);
        assertEquals(1, lowStock.size());
        assertEquals(p2.getId(), lowStock.get(0).getId());

        List<Product> outOfStock = catalogService.search(null, "out", null);
        assertEquals(1, outOfStock.size());
        assertEquals(p3.getId(), outOfStock.get(0).getId());

        List<Product> all = catalogService.search(null, null, null);
        assertEquals(3, all.size());
    }

    @Test
    void testToggleProductActive() {
        when(productRepo.findById(1L)).thenReturn(Optional.of(p1));
        when(productRepo.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        assertTrue(p1.isActive());
        Product toggled = catalogService.toggleProductActive(1L);
        assertFalse(toggled.isActive());
        verify(productRepo).save(p1);
        verify(eventPublisher).publishEvent(any(Object.class));
    }

    @Test
    void testBulkUpdateProductStatus() {
        when(productRepo.findById(1L)).thenReturn(Optional.of(p1));
        when(productRepo.findById(2L)).thenReturn(Optional.of(p2));

        int updated = catalogService.bulkUpdateProductStatus(List.of(1L, 2L), false);
        assertEquals(2, updated);
        assertFalse(p1.isActive());
        assertFalse(p2.isActive());
        verify(productRepo, times(2)).save(any(Product.class));
    }

    @Test
    void testBulkDeleteProductsProtectsOrderedProducts() {
        when(productRepo.findById(1L)).thenReturn(Optional.of(p1));
        when(productRepo.findById(2L)).thenReturn(Optional.of(p2));
        when(orderItemRepo.existsByProductId(1L)).thenReturn(true);  // has orders
        when(orderItemRepo.existsByProductId(2L)).thenReturn(false); // safe to delete

        CatalogService.BulkDeleteResult result = catalogService.bulkDeleteProducts(List.of(1L, 2L), orderItemRepo);
        assertEquals(1, result.deletedCount());
        assertEquals(1, result.skippedCount());
        verify(productRepo, times(1)).delete(p2);
        verify(productRepo, never()).delete(p1);
    }

    @Test
    void testSearchOrdersDateRangeAndKeyword() {
        when(orderRepo.findAll()).thenReturn(List.of(order1, order2));

        LocalDate from = LocalDate.now().minusDays(5);
        LocalDate to = LocalDate.now();

        List<CustomerOrder> filtered = adminService.searchOrders(null, null, from, to);
        assertEquals(1, filtered.size());
        assertEquals(order1.getId(), filtered.get(0).getId());

        List<CustomerOrder> byRecipient = adminService.searchOrders("Trần Thị B", null, null, null);
        assertEquals(1, byRecipient.size());
        assertEquals(order1.getId(), byRecipient.get(0).getId());

        List<CustomerOrder> byPhone = adminService.searchOrders("0988776655", null, null, null);
        assertEquals(1, byPhone.size());
        assertEquals(order1.getId(), byPhone.get(0).getId());
    }

    @Test
    void testDailyRevenueChart() {
        when(orderRepo.sumCompletedRevenueBetween(any(), any())).thenReturn(BigDecimal.valueOf(1500000));
        when(orderRepo.summarizeOrdersBetween(any(), any())).thenReturn(List.of());

        List<AdminService.DailyRevenuePoint> chart = adminService.getDailyRevenueChart(7);
        assertEquals(7, chart.size());
        assertNotNull(chart.get(0).date());
        assertNotNull(chart.get(0).label());
        assertEquals(BigDecimal.valueOf(1500000), chart.get(0).revenue());
    }

    @Test
    void testExportOrdersCsv() {
        byte[] csvBytes = adminService.exportOrdersCsv(List.of(order1));
        assertNotNull(csvBytes);
        assertTrue(csvBytes.length > 0);

        String csvText = new String(csvBytes, StandardCharsets.UTF_8);
        assertTrue(csvText.startsWith("\uFEFF")); // UTF-8 BOM check
        assertTrue(csvText.contains("Mã đơn,Khách hàng"));
        assertTrue(csvText.contains("201"));
        assertTrue(csvText.contains("Nguyễn Văn An"));
        assertTrue(csvText.contains("Trần Thị B"));
        assertTrue(csvText.contains("0988776655"));
        assertTrue(csvText.contains("COMPLETED"));
    }
}
