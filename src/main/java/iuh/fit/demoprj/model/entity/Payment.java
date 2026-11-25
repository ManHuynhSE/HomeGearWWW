package iuh.fit.demoprj.model.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Một lần thử thanh toán online cho một đơn hàng (VNPay, MoMo...).
 * Một đơn có thể có nhiều Payment (thanh toán lại tạo Payment mới);
 * chỉ Payment PENDING mới được tính là đang chờ.
 */
@Entity
@Table(name = "payments")
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    private CustomerOrder order;

    @Column(nullable = false, length = 16)
    private String provider;

    @Column(nullable = false, unique = true, length = 64)
    private String txnRef;

    /** Số tiền VND (số nguyên, không thập phân) đối chiếu với CustomerOrder.total. */
    @Column(nullable = false)
    private Long amount;

    /** PENDING / SUCCESS / FAILED / EXPIRED. */
    @Column(nullable = false, length = 16)
    private String status = "PENDING";

    /** Mã trả về của cổng thanh toán (00 = thành công với cả VNPay lẫn MoMo). */
    @Column(length = 16)
    private String responseCode;

    /** Callback gốc (query string / JSON) để đối soát, cắt ngắn ở 2000 ký tự. */
    @Column(length = 2000)
    private String rawResponse;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime updatedAt;

    protected Payment() {
    }

    public Payment(CustomerOrder order, String provider, String txnRef, Long amount) {
        this.order = order;
        this.provider = provider;
        this.txnRef = txnRef;
        this.amount = amount;
    }

    public Long getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    public String getProvider() { return provider; }
    public String getTxnRef() { return txnRef; }
    public Long getAmount() { return amount; }
    public String getStatus() { return status; }
    public String getResponseCode() { return responseCode; }
    public String getRawResponse() { return rawResponse; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public void setStatus(String status) {
        this.status = status;
        this.updatedAt = LocalDateTime.now();
    }

    public void setResponseCode(String responseCode) { this.responseCode = responseCode; }

    public void setRawResponse(String rawResponse) {
        this.rawResponse = rawResponse == null ? null
                : rawResponse.substring(0, Math.min(rawResponse.length(), 2000));
    }
}
