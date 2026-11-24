package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import iuh.fit.demoprj.controller.CartController;
import iuh.fit.demoprj.tracking.model.EventSource;
import iuh.fit.demoprj.tracking.model.EventType;
import iuh.fit.demoprj.tracking.service.TrackingContext;
import iuh.fit.demoprj.tracking.service.TrackingContextFactory;
import iuh.fit.demoprj.tracking.service.TrackingService;
import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.service.CatalogService;
import iuh.fit.demoprj.service.OrderService;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class CartControllerTest {

    @Test
    void addUsesRequestedQuantityAndReturnsToProductWhenAsked() {
        CatalogService catalog = mock(CatalogService.class);
        TrackingService tracking = mock(TrackingService.class);
        TrackingContextFactory contextFactory = mock(TrackingContextFactory.class);
        Product product = productWithId(25L, 5);
        when(catalog.getActiveProduct(25L)).thenReturn(product);
        CartController controller = new CartController(catalog, mock(OrderService.class), tracking, contextFactory);
        MockHttpSession session = new MockHttpSession();
        TrackingContext context = new TrackingContext(null, "a".repeat(64), false, false);
        when(contextFactory.create(null, session.getId(), null)).thenReturn(context);

        String redirect = controller.add(25L, 3, "detail", session,
                new RedirectAttributesModelMap(), null, new MockHttpServletRequest());

        assertEquals("redirect:/san-pham/bo-am-nuoc-25", redirect);
        Object cart = session.getAttribute("cart");
        assertTrue(cart instanceof Map<?, ?>);
        assertEquals(3, ((Map<?, ?>) cart).get(25L));
        org.mockito.Mockito.verify(tracking).record(25L, EventType.ADD_TO_CART, EventSource.DETAIL, context);
    }

    @Test
    void addRejectsQuantityAboveAvailableStockWithoutChangingCart() {
        CatalogService catalog = mock(CatalogService.class);
        TrackingService tracking = mock(TrackingService.class);
        TrackingContextFactory contextFactory = mock(TrackingContextFactory.class);
        Product product = productWithId(25L, 3);
        when(catalog.getActiveProduct(25L)).thenReturn(product);
        CartController controller = new CartController(catalog, mock(OrderService.class), tracking, contextFactory);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("cart", Map.of(25L, 2));
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        String redirect = controller.add(25L, 2, "cart", session,
                redirectAttributes, null, new MockHttpServletRequest());

        assertEquals("redirect:/cart", redirect);
        assertEquals(Map.of(25L, 2), session.getAttribute("cart"));
        assertTrue(redirectAttributes.getFlashAttributes().containsKey("cartError"));
        org.mockito.Mockito.verifyNoInteractions(tracking, contextFactory);
    }

    @Test
    void checkoutPreviewCalculatesFlatAndFreeShippingTotals() {
        CatalogService catalog = mock(CatalogService.class);
        TrackingService tracking = mock(TrackingService.class);
        TrackingContextFactory contextFactory = mock(TrackingContextFactory.class);
        Product product = productWithId(25L, 10);
        ReflectionTestUtils.setField(product, "price", BigDecimal.valueOf(200_000));
        when(catalog.findActiveProductsByIds(List.of(25L))).thenReturn(List.of(product));
        CartController controller = new CartController(catalog, mock(OrderService.class), tracking, contextFactory);
        ReflectionTestUtils.setField(controller, "freeShippingThreshold", BigDecimal.valueOf(500_000));
        ReflectionTestUtils.setField(controller, "shippingFlatFee", BigDecimal.valueOf(30_000));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("cart", Map.of(25L, 1));
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("checkout", controller.checkoutPage(session, model));
        assertEquals(BigDecimal.valueOf(200_000), model.getAttribute("subtotal"));
        assertEquals(BigDecimal.valueOf(30_000), model.getAttribute("shippingFee"));
        assertEquals(BigDecimal.valueOf(230_000), model.getAttribute("orderTotal"));

        session.setAttribute("cart", Map.of(25L, 3));
        model = new ExtendedModelMap();
        assertEquals("checkout", controller.checkoutPage(session, model));
        assertEquals(BigDecimal.ZERO, model.getAttribute("shippingFee"));
        assertEquals(BigDecimal.valueOf(600_000), model.getAttribute("orderTotal"));
    }

    @Test
    void viewPrunesHiddenAndDeletedProductsInsteadOfFailing() {
        CatalogService catalog = mock(CatalogService.class);
        Product active = productWithId(25L, 10);
        when(catalog.findActiveProductsByIds(List.of(25L, 26L, 27L))).thenReturn(List.of(active));
        CartController controller = new CartController(catalog, mock(OrderService.class),
                mock(TrackingService.class), mock(TrackingContextFactory.class));
        ReflectionTestUtils.setField(controller, "freeShippingThreshold", BigDecimal.valueOf(500_000));
        ReflectionTestUtils.setField(controller, "shippingFlatFee", BigDecimal.valueOf(30_000));
        MockHttpSession session = new MockHttpSession();
        Map<Long, Integer> cart = new LinkedHashMap<>();
        cart.put(25L, 1);
        cart.put(26L, 2); // hidden since it was added
        cart.put(27L, 1); // deleted since it was added
        session.setAttribute("cart", cart);
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("cart", controller.view(session, model));

        assertEquals(1, ((List<?>) model.getAttribute("cartLines")).size());
        assertEquals(Map.of(25L, 1), session.getAttribute("cart"));
        assertNotNull(model.getAttribute("cartNotice"));
    }

    @Test
    void checkoutPageRedirectsToCartWhenAllLinesWerePruned() {
        CatalogService catalog = mock(CatalogService.class);
        when(catalog.findActiveProductsByIds(List.of(26L))).thenReturn(List.of());
        CartController controller = new CartController(catalog, mock(OrderService.class),
                mock(TrackingService.class), mock(TrackingContextFactory.class));
        ReflectionTestUtils.setField(controller, "freeShippingThreshold", BigDecimal.valueOf(500_000));
        ReflectionTestUtils.setField(controller, "shippingFlatFee", BigDecimal.valueOf(30_000));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("cart", new LinkedHashMap<>(Map.of(26L, 1)));

        assertEquals("redirect:/cart", controller.checkoutPage(session, new ExtendedModelMap()));
        assertEquals(Map.of(), session.getAttribute("cart"));
    }

    private Product productWithId(Long id, int stock) {
        Product product = new Product("Bộ ấm nước", BigDecimal.valueOf(100_000), stock,
                "Ấm nước", new Category("Nhà bếp"));
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }
}
