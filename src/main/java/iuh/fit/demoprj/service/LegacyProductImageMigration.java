package iuh.fit.demoprj.service;

import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.ProductImage;
import iuh.fit.demoprj.repository.ProductRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LegacyProductImageMigration implements ApplicationRunner {
    private final ProductRepository products;

    public LegacyProductImageMigration(ProductRepository products) {
        this.products = products;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (Product product : products.findAll()) {
            if (product.getImageUrl() == null || product.getImageUrl().isBlank()) {
                continue;
            }
            List<ProductImage> images = product.getGalleryImages();
            ProductImage legacyPrimary = images.stream()
                    .filter(image -> Objects.equals(image.getImageUrl(), product.getImageUrl()))
                    .findFirst()
                    .orElse(null);
            if (legacyPrimary == null) {
                images.forEach(image -> image.setPrimary(false));
                legacyPrimary = new ProductImage(product.getImageUrl(), product.getImageAttribution(),
                        product.getImageSourceUrl(), null, true, 0);
                product.addGalleryImage(legacyPrimary);
            }
            ProductImage selectedPrimary = legacyPrimary;
            images.stream()
                    .sorted(Comparator.comparingInt(ProductImage::getDisplayOrder)
                            .thenComparing(image -> image.getId() == null ? Long.MAX_VALUE : image.getId()))
                    .forEach(image -> image.setPrimary(image == selectedPrimary));
            legacyPrimary.setDisplayOrder(0);
            int order = 1;
            for (ProductImage image : images) {
                if (image != legacyPrimary) {
                    image.setDisplayOrder(order++);
                }
            }
        }
    }
}
