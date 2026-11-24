package iuh.fit.demoprj.repository;

import iuh.fit.demoprj.model.entity.ProductImage;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {
    @Query("""
            select image
            from ProductImage image
            where image.product.id in :productIds
            order by image.product.id,
                case when image.primary then 0 else 1 end,
                image.displayOrder asc, image.id asc
            """)
    List<ProductImage> findByProductIdInOrdered(@Param("productIds") Collection<Long> productIds);
}
