package iuh.fit.demoprj.controller;

import iuh.fit.demoprj.service.CatalogService;
import iuh.fit.demoprj.service.ProductImageService;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.ProductImage;
import iuh.fit.demoprj.repository.OrderItemRepository;
import iuh.fit.demoprj.tracking.model.EventSource;
import iuh.fit.demoprj.tracking.model.EventType;
import iuh.fit.demoprj.tracking.service.TrackingContext;
import iuh.fit.demoprj.tracking.service.TrackingContextFactory;
import iuh.fit.demoprj.tracking.service.TrackingService;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import java.util.List;

@Controller
public class HomeController {
    private final CatalogService catalog;
    private final OrderItemRepository orderItems;
    private final ProductImageService productImages;
    private final TrackingService tracking;
    private final TrackingContextFactory trackingContextFactory;

    public HomeController(CatalogService catalog, OrderItemRepository orderItems,
                          ProductImageService productImages,
                          TrackingService tracking, TrackingContextFactory trackingContextFactory) {
        this.catalog = catalog;
        this.orderItems = orderItems;
        this.productImages = productImages;
        this.tracking = tracking;
        this.trackingContextFactory = trackingContextFactory;
    }

    @GetMapping("/")
    public String home(Model model) {
        List<Product> arrivals = catalog.getNewArrivals();
        model.addAttribute("newArrivalIds", arrivals.stream().map(Product::getId).toList());
        List<Product> bestSellingProducts = orderItems.findBestSellingProducts(PageRequest.of(0, 6));
        model.addAttribute("bestSellingProducts", bestSellingProducts);
        model.addAttribute("newArrivals", arrivals);
        addProductImages(model, bestSellingProducts, arrivals);
        return "home";
    }

    @GetMapping("/products")
    public String products(@RequestParam(required = false) String keyword,
                           @RequestParam(required = false) Long categoryId,
                           @RequestParam(required = false) BigDecimal minPrice,
                           @RequestParam(required = false) BigDecimal maxPrice,
                           @RequestParam(defaultValue = "false") boolean inStockOnly,
                           @RequestParam(defaultValue = "newest") String sort,
                           @RequestParam(defaultValue = "0") int page,
                           Model model) {
        int pageSize = 12;
        int pageIndex = Math.max(0, page);
        String normalizedSort = Set.of("priceAsc", "priceDesc", "newest", "bestSelling").contains(sort)
                ? sort : "newest";
        Page<Product> catalogPage;
        try {
            catalogPage = catalog.searchCatalog(keyword, categoryId, minPrice, maxPrice,
                    inStockOnly, normalizedSort, pageIndex, pageSize);
            if (catalogPage.getTotalPages() > 0 && pageIndex >= catalogPage.getTotalPages()) {
                pageIndex = catalogPage.getTotalPages() - 1;
                catalogPage = catalog.searchCatalog(keyword, categoryId, minPrice, maxPrice,
                        inStockOnly, normalizedSort, pageIndex, pageSize);
            }
        } catch (IllegalArgumentException ex) {
            model.addAttribute("filterError", ex.getMessage());
            catalogPage = Page.empty(PageRequest.of(0, pageSize, Sort.unsorted()));
            pageIndex = 0;
        }
        List<Product> arrivals = catalog.getNewArrivals();
        model.addAttribute("catalogPage", catalogPage);
        model.addAttribute("products", catalogPage.getContent());
        addProductImages(model, catalogPage.getContent());
        model.addAttribute("pageNumbers", pageNumbers(catalogPage));
        model.addAttribute("keyword", keyword == null ? "" : keyword.trim());
        model.addAttribute("categoryId", categoryId);
        model.addAttribute("minPrice", minPrice);
        model.addAttribute("maxPrice", maxPrice);
        model.addAttribute("inStockOnly", inStockOnly);
        model.addAttribute("sort", normalizedSort);
        model.addAttribute("page", pageIndex);
        model.addAttribute("newArrivalIds", arrivals.stream().map(Product::getId).toList());
        if (categoryId != null) model.addAttribute("selectedCategory", catalog.getCategory(categoryId));
        return "products";
    }

    @GetMapping("/products/suggestions")
    @ResponseBody
    public List<ProductSuggestion> suggestions(@RequestParam(required = false) String keyword) {
        if (keyword == null || keyword.trim().length() < 2) return List.of();
        return catalog.searchSuggestions(keyword.trim()).stream()
                .map(product -> new ProductSuggestion(
                        product.getId(), product.getName(), product.getPrice(), product.getStock(),
                        product.getCanonicalPath()))
                .toList();
    }

    @GetMapping("/products/{id}")
    public String legacyDetail(@PathVariable Long id, Model model, HttpServletRequest request,
                               Authentication authentication) {
        return renderProductDetail(catalog.getProductDetail(id), model, request, authentication);
    }

    @GetMapping("/san-pham/{slugAndId}")
    public String slugDetail(@PathVariable String slugAndId, Model model, HttpServletRequest request,
                             Authentication authentication) {
        int separator = slugAndId.lastIndexOf('-');
        if (separator <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Long id;
        try {
            id = Long.parseLong(slugAndId.substring(separator + 1));
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Product product = catalog.getProductDetail(id);
        String canonicalTail = product.getCanonicalPath().substring("/san-pham/".length());
        if (!slugAndId.equals(canonicalTail)) {
            return "redirect:" + product.getCanonicalPath();
        }
        return renderProductDetail(product, model, request, authentication);
    }

    private String renderProductDetail(Product product, Model model, HttpServletRequest request,
                                       Authentication authentication) {
        TrackingContext trackingContext = trackingContextFactory.create(
                authentication, request.getSession().getId(), request.getHeader("User-Agent"));
        tracking.record(product.getId(), EventType.PRODUCT_VIEW, EventSource.DETAIL, trackingContext);
        model.addAttribute("product", product);
        List<ProductGalleryItem> galleryImages = product.getGalleryImages().stream()
                .sorted(java.util.Comparator.comparing(ProductImage::isPrimary).reversed()
                        .thenComparingInt(ProductImage::getDisplayOrder))
                .map(image -> new ProductGalleryItem(
                        image.getImageUrl(), image.getImageAttribution(), image.getImageSourceUrl()))
                .toList();
        model.addAttribute("galleryImages", galleryImages);
        List<Product> relatedProducts = catalog.getRelatedProducts(product);
        addProductImages(model, relatedProducts);
        List<Product> arrivals = catalog.getNewArrivals();
        model.addAttribute("relatedProducts", relatedProducts);
        model.addAttribute("newArrivalIds", arrivals.stream().map(Product::getId).toList());
        model.addAttribute("pageTitle", product.getName() + " | HomeGear");
        String pageDescription = product.getDescription() == null ? "" : product.getDescription().trim();
        model.addAttribute("pageDescription", pageDescription.length() > 160
                ? pageDescription.substring(0, 157) + "..." : pageDescription);
        model.addAttribute("canonicalUrl", ServletUriComponentsBuilder.fromContextPath(request)
                .path(product.getCanonicalPath()).toUriString());
        return "product-detail";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    public record ProductSuggestion(Long id, String name, BigDecimal price, int stock, String url) {
    }

    public record ProductGalleryItem(String url, String attribution, String sourceUrl) {
    }

    private void addProductImages(Model model, List<Product>... productLists) {
        Set<Long> ids = new HashSet<>();
        for (List<Product> list : productLists) {
            if (list == null) {
                continue;
            }
            for (Product product : list) {
                if (product != null && product.getId() != null) {
                    ids.add(product.getId());
                }
            }
        }
        model.addAttribute("productImages", productImages.primaryImages(ids));
    }

    private List<Integer> pageNumbers(Page<?> page) {
        int totalPages = page.getTotalPages();
        if (totalPages == 0) return List.of();
        int start = Math.max(0, page.getNumber() - 2);
        int end = Math.min(totalPages - 1, start + 4);
        start = Math.max(0, end - 4);
        return IntStream.rangeClosed(start, end).boxed().toList();
    }
}



