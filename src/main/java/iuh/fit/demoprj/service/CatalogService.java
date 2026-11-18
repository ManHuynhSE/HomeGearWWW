package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.*;
import iuh.fit.demoprj.model.enums.Role;
import iuh.fit.demoprj.repository.*;

import java.util.List;
import java.time.LocalDateTime;
import java.net.URI;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final OrderItemRepository orderItems;
    private final ApplicationEventPublisher eventPublisher;

    public CatalogService(ProductRepository products, CategoryRepository categories,
                          OrderItemRepository orderItems, ApplicationEventPublisher eventPublisher) {
        this.products = products;
        this.categories = categories;
        this.orderItems = orderItems;
        this.eventPublisher = eventPublisher;
    }

    public List<Product> search(String keyword) {
        if (keyword == null || keyword.isBlank()) return products.findAll();
        return products.findByNameContainingIgnoreCaseOrDescriptionContainingIgnoreCase(keyword, keyword);
    }

    public List<Product> search(String keyword, String stockFilter, Long categoryId) {
        List<Product> all = products.findAll();
        String normalizedKeyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return all.stream()
                .filter(p -> categoryId == null || (p.getCategory() != null && p.getCategory().getId().equals(categoryId)))
                .filter(p -> normalizedKeyword.isBlank()
                        || p.getName().toLowerCase(Locale.ROOT).contains(normalizedKeyword)
                        || (p.getDescription() != null && p.getDescription().toLowerCase(Locale.ROOT).contains(normalizedKeyword))
                        || String.valueOf(p.getId()).equals(normalizedKeyword))
                .filter(p -> {
                    if ("low".equalsIgnoreCase(stockFilter)) return p.getStock() <= 5 && p.getStock() > 0;
                    if ("out".equalsIgnoreCase(stockFilter)) return p.getStock() <= 0;
                    if ("low_or_out".equalsIgnoreCase(stockFilter)) return p.getStock() <= 5;
                    return true;
                })
                .sorted((a, b) -> b.getId().compareTo(a.getId()))
                .toList();
    }

    public List<Product> searchSuggestions(String keyword) {
        return products.findActiveSuggestions(
                keyword, PageRequest.of(0, 7));
    }

    @Transactional(readOnly = true)
    public List<Product> searchProductsForAssistant(String keyword, String categoryName,
                                                     BigDecimal minPrice, BigDecimal maxPrice) {
        if (minPrice != null && minPrice.signum() < 0
                || maxPrice != null && maxPrice.signum() < 0
                || minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("Khoảng giá không hợp lệ.");
        }
        Long categoryId = null;
        if (categoryName != null && !categoryName.isBlank()) {
            Category category = categories.findByNameIgnoreCase(categoryName.trim()).orElse(null);
            if (category == null) return List.of();
            categoryId = category.getId();
        }
        Page<Product> page = searchCatalog(keyword, categoryId, minPrice, maxPrice,
                false, "newest", 0, 10);
        return page.getContent();
    }

    @Transactional(readOnly = true)
    public List<Product> findLowStockProducts(int threshold) {
        if (threshold < 0 || threshold > 100) {
            throw new IllegalArgumentException("Ngưỡng tồn kho phải từ 0 đến 100.");
        }
        return products.findTop20ByActiveTrueAndStockLessThanEqualOrderByStockAscIdAsc(threshold);
    }

    @Transactional(readOnly = true)
    public List<CategoryProductCount> countProductsByCategory() {
        return categories.findAll().stream()
                .limit(20)
                .map(category -> new CategoryProductCount(category.getName(),
                        products.countByCategoryId(category.getId())))
                .toList();
    }

    public Page<Product> searchCatalog(String keyword, Long categoryId, BigDecimal minPrice,
                                        BigDecimal maxPrice, boolean inStockOnly,
                                        String sortBy, int page, int pageSize) {
        if (minPrice != null && minPrice.signum() < 0
                || maxPrice != null && maxPrice.signum() < 0
                || minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new IllegalArgumentException("Khoảng giá không hợp lệ.");
        }
        String normalizedKeyword = keyword == null || keyword.isBlank() ? null : keyword.trim();
        Sort sort = "bestSelling".equals(sortBy) ? Sort.unsorted() : catalogSort(sortBy);
        Pageable pageable = PageRequest.of(Math.max(0, page), pageSize, sort);
        if ("bestSelling".equals(sortBy)) {
            return orderItems.findBestSellingCatalog(categoryId, normalizedKeyword,
                    minPrice, maxPrice, inStockOnly, pageable);
        }
        return products.searchCatalog(normalizedKeyword, categoryId, minPrice, maxPrice,
                inStockOnly, pageable);
    }

    private Sort catalogSort(String sortBy) {
        return switch (sortBy == null ? "" : sortBy) {
            case "priceAsc" -> Sort.by(Sort.Direction.ASC, "price").and(Sort.by(Sort.Direction.DESC, "id"));
            case "priceDesc" -> Sort.by(Sort.Direction.DESC, "price").and(Sort.by(Sort.Direction.DESC, "id"));
            default -> Sort.by(Sort.Direction.DESC, "id");
        };
    }

    public List<Product> getNewArrivals() {
        return products.findTop6ByActiveTrueOrderByIdDesc();
    }

    public List<Product> getActivePromotions(LocalDateTime now) {
        return products.findByActiveTrueAndOriginalPriceIsNotNullAndPromotionStartsAtLessThanEqualAndPromotionEndsAtGreaterThanOrderByPromotionEndsAtAsc(
                now, now);
    }

    public Product getProduct(Long id) {
        return products.findById(id).orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm."));
    }

    public Product getActiveProduct(Long id) {
        return products.findByIdAndActiveTrue(id)
                .orElseThrow(() -> new IllegalArgumentException("Sản phẩm không tồn tại hoặc đã ngừng kinh doanh."));
    }

    @Transactional(readOnly = true)
    public List<Product> findActiveProductsByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return products.findByIdInAndActiveTrue(ids);
    }

    @Transactional(readOnly = true)
    public Product getProductDetail(Long id) {
        Product product = products.findDetailById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm."));
        product.getSpecifications().size();
        return product;
    }

    @Transactional(readOnly = true)
    public String getProductSpecificationsText(Long id) {
        return getProduct(id).getSpecifications().stream()
                .map(specification -> specification.getLabel() + " | " + specification.getValue()
                        + " | " + (specification.getUnit() == null ? "" : specification.getUnit()))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    public List<Product> getRelatedProducts(Product product) {
        return products.findTop4ByCategory_IdAndActiveTrueAndIdNotOrderByIdDesc(
                product.getCategory().getId(), product.getId());
    }

    public List<Category> getCategories() {
        return categories.findAll();
    }

    public Category getCategory(Long id) {
        return categories.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy danh mục."));
    }

    @Transactional
    public Category saveCategory(Long id, String name) {
        String normalizedName = name == null ? "" : name.trim();
        if (normalizedName.isBlank()) {
            throw new IllegalArgumentException("Tên danh mục không được để trống.");
        }
        boolean duplicate = id == null
                ? categories.existsByNameIgnoreCase(normalizedName)
                : categories.existsByNameIgnoreCaseAndIdNot(normalizedName, id);
        if (duplicate) {
            throw new IllegalArgumentException("Tên danh mục đã tồn tại.");
        }
        Category category = id == null ? new Category(normalizedName) : getCategory(id);
        category.setName(normalizedName);
        Category saved = categories.save(category);
        eventPublisher.publishEvent(new CategoryCatalogChangedEvent(saved.getId()));
        return saved;
    }

    @Transactional
    public void deleteCategory(Long id) {
        getCategory(id);
        if (products.existsByCategoryId(id)) {
            throw new IllegalArgumentException("Danh mục đang có sản phẩm, không thể xóa.");
        }
        categories.deleteById(id);
    }

    @Transactional
    public Product saveProduct(Long id, String name, java.math.BigDecimal price, int stock,
                               java.math.BigDecimal originalPrice, LocalDateTime promotionStartsAt,
                               LocalDateTime promotionEndsAt, String description,
                               String imageUrl, String imageAttribution, String imageSourceUrl,
                               String specificationText, Long categoryId) {
        return saveProduct(id, name, price, stock, originalPrice, promotionStartsAt,
                promotionEndsAt, description, imageUrl, imageAttribution, imageSourceUrl,
                specificationText, categoryId, true);
    }

    @Transactional
    public Product saveProduct(Long id, String name, java.math.BigDecimal price, int stock,
                               java.math.BigDecimal originalPrice, LocalDateTime promotionStartsAt,
                               LocalDateTime promotionEndsAt, String description,
                               String imageUrl, String imageAttribution, String imageSourceUrl,
                               String specificationText, Long categoryId, boolean active) {
        String normalizedName = name == null ? "" : name.trim();
        if (normalizedName.isBlank() || price == null || price.signum() <= 0 || stock < 0) {
            throw new IllegalArgumentException("Tên bắt buộc; giá phải lớn hơn 0; tồn kho không được âm.");
        }
        List<ProductSpecification> specifications = parseSpecifications(specificationText);
        if (originalPrice == null && (promotionStartsAt != null || promotionEndsAt != null)
                || originalPrice != null && (originalPrice.compareTo(price) <= 0
                || promotionStartsAt == null || promotionEndsAt == null
                || !promotionEndsAt.isAfter(promotionStartsAt))) {
            throw new IllegalArgumentException("Khuyến mãi cần giá gốc lớn hơn giá bán và thời gian bắt đầu/kết thúc hợp lệ.");
        }
        Category category = getCategory(categoryId);
        boolean duplicate = id == null
                ? products.existsByNameIgnoreCaseAndCategoryId(normalizedName, categoryId)
                : products.existsByNameIgnoreCaseAndCategoryIdAndIdNot(normalizedName, categoryId, id);
        if (duplicate) {
            throw new IllegalArgumentException("Tên sản phẩm đã tồn tại trong danh mục.");
        }
        Product product = id == null ? new Product(normalizedName, price, stock, description, category)
                : getProduct(id);
        product.setName(normalizedName);
        product.setPrice(price);
        product.setOriginalPrice(originalPrice);
        product.setPromotionStartsAt(promotionStartsAt);
        product.setPromotionEndsAt(promotionEndsAt);
        product.setStock(stock);
        product.setActive(active);
        product.setDescription(description == null ? "" : description.trim());
        product.setImageUrl(normalizeImageUrl(imageUrl));
        String normalizedAttribution = imageAttribution == null || imageAttribution.isBlank()
                ? null : imageAttribution.trim();
        String normalizedImageSourceUrl = normalizeImageUrl(imageSourceUrl);
        if (normalizedAttribution != null && normalizedImageSourceUrl == null) {
            throw new IllegalArgumentException("Nguồn ghi công ảnh cần có URL nguồn.");
        }
        product.setImageAttribution(normalizedAttribution);
        product.setImageSourceUrl(normalizedImageSourceUrl);
        product.setSpecifications(specifications);
        product.setCategory(category);
        Product saved = products.save(product);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent(saved.getId()));
        return saved;
    }

    private List<ProductSpecification> parseSpecifications(String text) {
        List<ProductSpecification> specifications = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        if (text == null || text.isBlank()) return specifications;
        String[] lines = text.split("\\R");
        if (lines.length > 30) {
            throw new IllegalArgumentException("Mỗi sản phẩm nhập tối đa 30 thông số.");
        }
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index].trim();
            if (line.isEmpty()) continue;
            String[] fields = line.split("\\|", -1);
            if (fields.length != 3) {
                throw new IllegalArgumentException("Dòng " + (index + 1)
                        + " cần đúng định dạng: Tên | Giá trị | Đơn vị.");
            }
            String label = fields[0].trim();
            String value = fields[1].trim();
            String unit = fields[2].trim();
            if (label.isBlank() || value.isBlank() || label.length() > 100
                    || value.length() > 200 || unit.length() > 40) {
                throw new IllegalArgumentException("Dòng " + (index + 1)
                        + " có tên/giá trị trống hoặc vượt giới hạn ký tự.");
            }
            String key = Normalizer.normalize(label.replace('đ', 'd').replace('Đ', 'D'),
                            Normalizer.Form.NFD)
                    .replaceAll("\\p{M}+", "")
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "-")
                    .replaceAll("(^-|-$)", "");
            if (key.isBlank() || !keys.add(key)) {
                throw new IllegalArgumentException("Tên thông số bị trùng hoặc không hợp lệ ở dòng "
                        + (index + 1) + ".");
            }
            specifications.add(new ProductSpecification(
                    key, label, value, unit.isBlank() ? null : unit, specifications.size()));
        }
        return specifications;
    }

    private String normalizeImageUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) return null;
        String normalized = imageUrl.trim();
        if (normalized.startsWith("/") && !normalized.startsWith("//")) return normalized;
        try {
            URI uri = URI.create(normalized);
            if (uri.isAbsolute() && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) {
                return normalized;
            }
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Ảnh sản phẩm phải là đường dẫn nội bộ hoặc URL HTTPS hợp lệ.");
        }
        throw new IllegalArgumentException("Ảnh sản phẩm phải là đường dẫn nội bộ hoặc URL HTTPS hợp lệ.");
    }

    public record CategoryProductCount(String categoryName, long productCount) {
    }

    @Transactional
    public void deleteProduct(Long id, iuh.fit.demoprj.repository.OrderItemRepository orderItems) {
        getProduct(id);
        if (orderItems.existsByProductId(id)) {
            throw new IllegalArgumentException("Sản phẩm đã có trong đơn hàng, không thể xóa.");
        }
        products.deleteById(id);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent(id));
    }

    @Transactional
    public Product toggleProductActive(Long id) {
        Product product = getProduct(id);
        product.setActive(!product.isActive());
        Product saved = products.save(product);
        eventPublisher.publishEvent(new ProductCatalogChangedEvent(saved.getId()));
        return saved;
    }

    @Transactional
    public int bulkUpdateProductStatus(List<Long> ids, boolean active) {
        if (ids == null || ids.isEmpty()) return 0;
        int count = 0;
        for (Long id : ids) {
            Product product = products.findById(id).orElse(null);
            if (product != null) {
                product.setActive(active);
                products.save(product);
                eventPublisher.publishEvent(new ProductCatalogChangedEvent(product.getId()));
                count++;
            }
        }
        return count;
    }

    @Transactional
    public BulkDeleteResult bulkDeleteProducts(List<Long> ids, OrderItemRepository orderItems) {
        if (ids == null || ids.isEmpty()) return new BulkDeleteResult(0, 0);
        int deleted = 0;
        int skipped = 0;
        for (Long id : ids) {
            Product product = products.findById(id).orElse(null);
            if (product != null) {
                if (orderItems.existsByProductId(id)) {
                    skipped++;
                } else {
                    products.delete(product);
                    eventPublisher.publishEvent(new ProductCatalogChangedEvent(id));
                    deleted++;
                }
            }
        }
        return new BulkDeleteResult(deleted, skipped);
    }

    public record BulkDeleteResult(int deletedCount, int skippedCount) {}
}

