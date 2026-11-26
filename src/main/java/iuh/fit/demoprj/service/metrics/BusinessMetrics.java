package iuh.fit.demoprj.service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Metric nghiep vu cua shop (ngoai metric mac dinh cua Actuator/JVM/HTTP).
 * Counter chi tang, khong bao gio reset trong luc app chay — Alloy keo
 * moi 15s va Grafana tinh rate() tu do.
 */
@Component
public class BusinessMetrics {

    private final MeterRegistry registry;

    public BusinessMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** Don moi tao xong, phan biet theo phuong thuc thanh toan (COD/VNPAY). */
    public void orderCreated(String paymentMethod) {
        Counter.builder("homegear.orders.created")
                .tag("method", paymentMethod == null ? "UNKNOWN" : paymentMethod)
                .register(registry)
                .increment();
    }

    /** Mot lan thu thanh toan moi duoc tao (txnRef moi), theo cong (VNPAY). */
    public void paymentAttemptCreated(String providerCode) {
        Counter.builder("homegear.payments.created")
                .tag("provider", providerCode == null ? "UNKNOWN" : providerCode)
                .register(registry)
                .increment();
    }

    /** Ket qua xu ly IPN: success / already_processed / invalid_signature / not_found / invalid_amount / failed. */
    public void ipnOutcome(String outcome) {
        Counter.builder("homegear.payments.ipn")
                .tag("outcome", outcome == null ? "unknown" : outcome)
                .register(registry)
                .increment();
    }

    /** So don qua han bi huy + hoan kho trong mot lan chay cua job don dep. */
    public void ordersExpired(int count) {
        Counter.builder("homegear.orders.expired")
                .register(registry)
                .increment(count);
    }
}
