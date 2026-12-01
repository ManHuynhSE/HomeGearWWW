package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;

import iuh.fit.demoprj.model.entity.Category;
import iuh.fit.demoprj.model.entity.Product;
import iuh.fit.demoprj.repository.CategoryRepository;
import iuh.fit.demoprj.repository.ProductRepository;
import iuh.fit.demoprj.service.CatalogService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class CatalogServiceSpecificationUpdateTest {

    @Autowired
    private CatalogService catalog;
    @Autowired
    private CategoryRepository categories;
    @Autowired
    private ProductRepository products;

    @Test
    void updateProductWithSameSpecificationsSucceedsWhenOnlyStockChanges() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        Category category = categories.saveAndFlush(new Category("Kiểm thử thông số-" + unique));
        String name = "Sản phẩm kiểm thử thông số-" + unique;
        String specText = "Độ phân giải | 1080p |\nChức năng | Làm mát |";
        Product created = catalog.saveProduct(null, name, new BigDecimal("1000"),
                5, "", specText, category.getId());
        products.flush();

        Product updated = catalog.saveProduct(created.getId(), name, new BigDecimal("1000"),
                12, "", specText, category.getId());
        // Flush để lệnh INSERT chạm DB thật trong test này: không có bản sửa,
        // flush này ném DataIntegrityViolationException (Duplicate entry)
        // vì dòng thông số cũ chưa bị xóa.
        products.flush();

        assertEquals(12, updated.getStock());
        assertEquals(2, updated.getSpecifications().size());
        assertEquals("do-phan-giai", updated.getSpecifications().get(0).getSpecKey());
        assertEquals("chuc-nang", updated.getSpecifications().get(1).getSpecKey());
    }
}
