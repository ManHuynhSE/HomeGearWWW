package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.model.entity.ProductImage;
import iuh.fit.demoprj.repository.ProductImageRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.service.ProductImageService;
import iuh.fit.demoprj.storage.S3ImageStorage;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ProductImageServiceTest {
    @Mock
    private ProductRepository products;
    @Mock
    private ProductImageRepository images;
    @Mock
    private S3ImageStorage storage;
    private ProductImageService service;
    private Product product;

    @BeforeEach
    void setUp() {
        service = new ProductImageService(products, images, storage);
        product = new Product("Nồi chiên", BigDecimal.valueOf(100_000), 3,
                "", new Category("Nhà bếp"));
        ReflectionTestUtils.setField(product, "id", 12L);
        when(products.findById(12L)).thenReturn(Optional.of(product));
        when(products.saveAndFlush(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            long id = 1;
            for (ProductImage image : saved.getGalleryImages()) {
                if (image.getId() == null) {
                    ReflectionTestUtils.setField(image, "id", id++);
                }
            }
            return saved;
        });
    }

    @Test
    void uploadAddsImagesAndUsesTheFirstAsPrimary() {
        when(storage.uploadProductImage(any(), any()))
                .thenReturn(new S3ImageStorage.StoredImage("products/12/one.webp", "https://s3.test/one.webp"))
                .thenReturn(new S3ImageStorage.StoredImage("products/12/two.webp", "https://s3.test/two.webp"));
        List<MockMultipartFile> files = List.of(
                imageFile("one.webp"), imageFile("two.webp"));

        List<ProductImageService.ProductImageView> result = service.addImages(12L, List.copyOf(files));

        assertEquals(2, result.size());
        assertTrue(result.get(0).primary());
        assertFalse(result.get(1).primary());
        assertEquals("https://s3.test/one.webp", result.get(0).imageUrl());
        assertEquals(2, product.getGalleryImages().size());
    }

    @Test
    void selectingAndDeletingPrimaryKeepsOnePrimaryAndRemovesItsS3Object() {
        ProductImage first = new ProductImage("https://s3.test/one.webp", null, null,
                "products/12/one.webp", true, 0);
        ProductImage second = new ProductImage("https://s3.test/two.webp", null, null,
                "products/12/two.webp", false, 1);
        ReflectionTestUtils.setField(first, "id", 1L);
        ReflectionTestUtils.setField(second, "id", 2L);
        product.addGalleryImage(first);
        product.addGalleryImage(second);

        var afterSelect = service.setPrimary(12L, 2L);
        assertEquals("https://s3.test/two.webp", primaryImageUrl(product));
        assertTrue(afterSelect.get(0).primary());

        var afterDelete = service.deleteImage(12L, 2L);
        assertEquals(1, afterDelete.size());
        assertTrue(afterDelete.get(0).primary());
        assertEquals("https://s3.test/one.webp", primaryImageUrl(product));
        verify(storage).delete("products/12/two.webp");
    }

    private String primaryImageUrl(Product product) {
        return product.getGalleryImages().stream()
                .filter(ProductImage::isPrimary)
                .findFirst()
                .orElseThrow()
                .getImageUrl();
    }

    private MockMultipartFile imageFile(String name) {
        return new MockMultipartFile("images", name, "image/webp", new byte[] {1, 2, 3});
    }
}
