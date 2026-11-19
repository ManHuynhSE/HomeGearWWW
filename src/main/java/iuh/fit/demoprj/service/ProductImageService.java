package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.ProductImage;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.storage.S3ImageStorage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProductImageService {
    private static final Logger logger = LoggerFactory.getLogger(ProductImageService.class);
    private static final int MAX_IMAGES_PER_PRODUCT = 5;

    private final ProductRepository products;
    private final S3ImageStorage storage;

    public ProductImageService(ProductRepository products, S3ImageStorage storage) {
        this.products = products;
        this.storage = storage;
    }

    @Transactional(readOnly = true)
    public List<ProductImageView> listImages(Long productId) {
        Product product = findProduct(productId);
        List<ProductImage> images = new ArrayList<>(orderedImages(product));
        if (hasLegacyImage(product) && images.stream()
                .noneMatch(image -> product.getImageUrl().equals(image.getImageUrl()))) {
            List<ProductImageView> result = new ArrayList<>();
            result.add(new ProductImageView(null, product.getImageUrl(), product.getImageAttribution(),
                    product.getImageSourceUrl(), true, 0));
            images.stream().map(ProductImageService::toView)
                    .map(image -> new ProductImageView(image.id(), image.imageUrl(), image.attribution(),
                            image.sourceUrl(), false, image.displayOrder() + 1))
                    .forEach(result::add);
            return List.copyOf(result);
        }
        ProductImage selectedPrimary = images.stream()
                .filter(ProductImage::isPrimary)
                .findFirst()
                .orElseGet(() -> images.stream()
                        .filter(image -> Objects.equals(image.getImageUrl(), product.getImageUrl()))
                        .findFirst()
                        .orElse(images.isEmpty() ? null : images.get(0)));
        return images.stream()
                .map(image -> toView(image, image == selectedPrimary))
                .toList();
    }

    @Transactional
    public List<ProductImageView> addImages(Long productId, List<MultipartFile> files) {
        Product product = findProduct(productId);
        List<MultipartFile> validFiles = files == null ? List.of()
                : files.stream().filter(file -> file != null && !file.isEmpty()).toList();
        if (validFiles.isEmpty()) {
            return listImages(productId);
        }

        migrateLegacyImage(product);
        List<ProductImage> images = new ArrayList<>(orderedImages(product));
        if (images.size() + validFiles.size() > MAX_IMAGES_PER_PRODUCT) {
            throw new IllegalArgumentException("Mỗi sản phẩm được lưu tối đa 5 ảnh.");
        }

        boolean hasPrimary = images.stream().anyMatch(ProductImage::isPrimary);
        List<String> uploadedKeys = new ArrayList<>();
        try {
            for (MultipartFile file : validFiles) {
                S3ImageStorage.StoredImage stored = storage.uploadProductImage(productId, file);
                uploadedKeys.add(stored.objectKey());
                ProductImage image = new ProductImage(stored.publicUrl(), null, null,
                        stored.objectKey(), !hasPrimary, images.size());
                if (!hasPrimary) {
                    hasPrimary = true;
                }
                product.addGalleryImage(image);
                images.add(image);
            }
            synchronizePrimaryImage(product);
            products.saveAndFlush(product);
            return orderedImages(product).stream().map(ProductImageService::toView).toList();
        } catch (RuntimeException exception) {
            for (String key : uploadedKeys) {
                try {
                    storage.delete(key);
                } catch (RuntimeException cleanupException) {
                    logger.error("Could not clean up uploaded product image after failed save: key={}",
                            key, cleanupException);
                }
            }
            throw exception;
        }
    }

    @Transactional
    public List<ProductImageView> setPrimary(Long productId, Long imageId) {
        Product product = findProduct(productId);
        ProductImage selected = findImage(product, imageId);
        List<ProductImage> ordered = orderedImages(product);
        selected.setPrimary(true);
        selected.setDisplayOrder(0);
        int nextOrder = 1;
        for (ProductImage image : ordered) {
            image.setPrimary(image == selected);
            if (image != selected) {
                image.setDisplayOrder(nextOrder++);
            }
        }
        synchronizePrimaryImage(product);
        products.saveAndFlush(product);
        return orderedImages(product).stream().map(ProductImageService::toView).toList();
    }

    @Transactional
    public List<ProductImageView> deleteImage(Long productId, Long imageId) {
        Product product = findProduct(productId);
        ProductImage selected = findImage(product, imageId);
        String objectKey = selected.getObjectKey();
        if (objectKey != null && !objectKey.isBlank()) {
            storage.delete(objectKey);
        }
        product.removeGalleryImage(selected);

        List<ProductImage> remaining = orderedImages(product);
        if (!remaining.isEmpty() && remaining.stream().noneMatch(ProductImage::isPrimary)) {
            remaining.get(0).setPrimary(true);
        }
        synchronizePrimaryImage(product);
        products.saveAndFlush(product);
        return orderedImages(product).stream().map(ProductImageService::toView).toList();
    }

    private Product findProduct(Long productId) {
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException("Mã sản phẩm không hợp lệ.");
        }
        return products.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm."));
    }

    private ProductImage findImage(Product product, Long imageId) {
        return product.getGalleryImages().stream()
                .filter(image -> Objects.equals(image.getId(), imageId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy ảnh của sản phẩm."));
    }

    private void migrateLegacyImage(Product product) {
        List<ProductImage> images = orderedImages(product);
        if (hasLegacyImage(product)) {
            ProductImage legacyPrimary = images.stream()
                    .filter(image -> product.getImageUrl().equals(image.getImageUrl()))
                    .findFirst()
                    .orElse(null);
            images.forEach(image -> image.setPrimary(false));
            if (legacyPrimary == null) {
                legacyPrimary = new ProductImage(product.getImageUrl(), product.getImageAttribution(),
                        product.getImageSourceUrl(), null, true, 0);
                product.addGalleryImage(legacyPrimary);
            } else {
                legacyPrimary.setPrimary(true);
            }
            legacyPrimary.setDisplayOrder(0);
            for (int index = 0; index < images.size(); index++) {
                if (images.get(index) != legacyPrimary) {
                    images.get(index).setDisplayOrder(index + 1);
                }
            }
        }
    }

    private boolean hasLegacyImage(Product product) {
        return product.getImageUrl() != null && !product.getImageUrl().isBlank();
    }

    private List<ProductImage> orderedImages(Product product) {
        return product.getGalleryImages().stream()
                .sorted(Comparator.comparingInt(ProductImage::getDisplayOrder)
                        .thenComparing(image -> image.getId() == null ? Long.MAX_VALUE : image.getId()))
                .toList();
    }

    private void synchronizePrimaryImage(Product product) {
        List<ProductImage> images = orderedImages(product);
        ProductImage primary = images.stream().filter(ProductImage::isPrimary).findFirst().orElse(null);
        if (primary == null && !images.isEmpty()) {
            primary = images.get(0);
            primary.setPrimary(true);
        }
        product.setImageUrl(primary == null ? null : primary.getImageUrl());
        product.setImageAttribution(primary == null ? null : primary.getImageAttribution());
        product.setImageSourceUrl(primary == null ? null : primary.getImageSourceUrl());
    }

    private static ProductImageView toView(ProductImage image) {
        return new ProductImageView(image.getId(), image.getImageUrl(), image.getImageAttribution(),
                image.getImageSourceUrl(), image.isPrimary(), image.getDisplayOrder());
    }

    private static ProductImageView toView(ProductImage image, boolean primary) {
        return new ProductImageView(image.getId(), image.getImageUrl(), image.getImageAttribution(),
                image.getImageSourceUrl(), primary, image.getDisplayOrder());
    }

    public record ProductImageView(Long id, String imageUrl, String attribution, String sourceUrl,
                                    boolean primary, int displayOrder) {
    }
}
