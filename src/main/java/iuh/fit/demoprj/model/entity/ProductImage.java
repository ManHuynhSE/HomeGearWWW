package iuh.fit.demoprj.model.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "product_images")
public class ProductImage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false, length = 1000)
    private String imageUrl;

    @Column(name = "object_key", length = 500)
    private String objectKey;

    @Column(length = 255)
    private String imageAttribution;

    @Column(length = 1000)
    private String imageSourceUrl;

    @Column(name = "is_primary", nullable = false, columnDefinition = "boolean not null default false")
    private boolean primary;

    @Column(name = "display_order", nullable = false, columnDefinition = "integer not null default 0")
    private int displayOrder;

    protected ProductImage() {
    }

    public ProductImage(String imageUrl, String imageAttribution, String imageSourceUrl) {
        this.imageUrl = imageUrl;
        this.imageAttribution = imageAttribution;
        this.imageSourceUrl = imageSourceUrl;
    }

    public ProductImage(String imageUrl, String imageAttribution, String imageSourceUrl,
                        String objectKey, boolean primary, int displayOrder) {
        this.imageUrl = imageUrl;
        this.imageAttribution = imageAttribution;
        this.imageSourceUrl = imageSourceUrl;
        this.objectKey = objectKey;
        this.primary = primary;
        this.displayOrder = displayOrder;
    }

    public Long getId() { return id; }
    public String getImageUrl() { return imageUrl; }
    public String getObjectKey() { return objectKey; }
    public String getImageAttribution() { return imageAttribution; }
    public String getImageSourceUrl() { return imageSourceUrl; }
    public boolean isPrimary() { return primary; }
    public int getDisplayOrder() { return displayOrder; }
    public Product getProduct() { return product; }
    public void setProduct(Product product) { this.product = product; }
    public void setPrimary(boolean primary) { this.primary = primary; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
}
