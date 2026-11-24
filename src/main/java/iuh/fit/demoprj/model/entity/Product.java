package iuh.fit.demoprj.model.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int stock;

    @Column(nullable = false, columnDefinition = "boolean not null default true")
    private boolean active = true;

    @Column(nullable = false, length = 2000)
    private String description = "";

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC, id ASC")
    private List<ProductImage> galleryImages = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("displayOrder ASC, id ASC")
    private List<ProductSpecification> specifications = new ArrayList<>();

    protected Product() {
    }

    public Product(String name, BigDecimal price, int stock, String description, Category category) {
        this.name = name;
        this.price = price;
        this.stock = stock;
        this.description = description;
        this.category = category;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public BigDecimal getPrice() { return price; }
    public int getStock() { return stock; }
    public boolean isActive() { return active; }
    public String getDescription() { return description; }
    public Category getCategory() { return category; }
    public List<ProductImage> getGalleryImages() { return galleryImages; }
    public List<ProductSpecification> getSpecifications() { return specifications; }
    public String getSku() {
        return id == null ? "" : String.format(Locale.ROOT, "HG-%06d", id);
    }
    public String getSlug() {
        String normalized = Normalizer.normalize(name.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        return normalized.isBlank() ? "san-pham" : normalized;
    }
    public String getCanonicalPath() {
        return id == null ? "/products" : "/san-pham/" + getSlug() + "-" + id;
    }
    public void addGalleryImage(ProductImage image) {
        image.setProduct(this);
        galleryImages.add(image);
    }
    public void removeGalleryImage(ProductImage image) {
        galleryImages.remove(image);
        image.setProduct(null);
    }
    public void setSpecifications(List<ProductSpecification> specifications) {
        this.specifications.clear();
        if (specifications != null) {
            specifications.forEach(specification -> {
                specification.setProduct(this);
                this.specifications.add(specification);
            });
        }
    }
    public void setName(String name) { this.name = name; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public void setStock(int stock) { this.stock = stock; }
    public void setActive(boolean active) { this.active = active; }
    public void setDescription(String description) { this.description = description; }
    public void setCategory(Category category) { this.category = category; }
}


