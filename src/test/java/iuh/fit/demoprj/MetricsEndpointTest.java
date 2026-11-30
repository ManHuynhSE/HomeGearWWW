package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import iuh.fit.demoprj.service.metrics.BusinessMetrics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Actuator + Prometheus: endpoint /actuator/prometheus mo public (Alloy keo
 * khong can dang nhap) va metric nghiep vu xuat hien trong registry.
 * Chay trong transaction va rollback nen khong lam ban DB dev.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MetricsEndpointTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BusinessMetrics businessMetrics;

    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    void prometheusEndpointIsPublicAndExposesJvmMetrics() throws Exception {
        // Timer http_server_requests chỉ xuất hiện sau khi có ít nhất 1 request
        // được ghi nhận; tự tạo 1 request trước khi scrape để test không phụ
        // thuộc vào test class nào chạy trước trong cùng context.
        mockMvc.perform(get("/")).andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        assertTrue(body.contains("jvm_memory_used_bytes"));
        assertTrue(body.contains("http_server_requests_seconds_count")
                || body.contains("http_server_requests_seconds"));
    }

    @Test
    void businessCountersAreRegistered() {
        // Counter là global trong context dùng chung giữa các test class nên
        // giá trị tuyệt đối phụ thuộc thứ tự chạy (trên CI đã có 8 lần tạo
        // payment VNPay trước test này). Chỉ assert phần TĂNG thêm.
        double ordersBefore = count("homegear.orders.created", "method", "COD");
        double paymentsBefore = count("homegear.payments.created", "provider", "VNPAY");
        double ipnBefore = count("homegear.payments.ipn", "outcome", "success");
        double expiredBefore = count("homegear.orders.expired");

        businessMetrics.orderCreated("COD");
        businessMetrics.paymentAttemptCreated("VNPAY");
        businessMetrics.ipnOutcome("success");
        businessMetrics.ordersExpired(2);

        assertEquals(1.0, count("homegear.orders.created", "method", "COD") - ordersBefore);
        assertEquals(1.0, count("homegear.payments.created", "provider", "VNPAY") - paymentsBefore);
        assertEquals(1.0, count("homegear.payments.ipn", "outcome", "success") - ipnBefore);
        assertEquals(2.0, count("homegear.orders.expired") - expiredBefore);
    }

    /** Giá trị counter, 0.0 nếu counter chưa tồn tại trong registry. */
    private double count(String name, String... tags) {
        Counter counter = meterRegistry.find(name).tags(tags).counter();
        return counter == null ? 0.0 : counter.count();
    }
}
