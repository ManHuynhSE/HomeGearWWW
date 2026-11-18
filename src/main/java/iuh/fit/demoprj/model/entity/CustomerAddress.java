package iuh.fit.demoprj.model.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "customer_addresses")
public class CustomerAddress {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private UserAccount customer;

    @Column(nullable = false, length = 120)
    private String recipientName;

    @Column(nullable = false, length = 32)
    private String phone;

    @Column(nullable = false, length = 500)
    private String addressDetail;

    @Column(nullable = false)
    private boolean isDefault = false;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected CustomerAddress() {
    }

    public CustomerAddress(UserAccount customer, String recipientName, String phone, String addressDetail, boolean isDefault) {
        this.customer = customer;
        this.recipientName = recipientName;
        this.phone = phone;
        this.addressDetail = addressDetail;
        this.isDefault = isDefault;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public UserAccount getCustomer() { return customer; }
    public String getRecipientName() { return recipientName; }
    public String getPhone() { return phone; }
    public String getAddressDetail() { return addressDetail; }
    public boolean isDefault() { return isDefault; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setAddressDetail(String addressDetail) { this.addressDetail = addressDetail; }
    public void setDefault(boolean isDefault) { this.isDefault = isDefault; }
}
