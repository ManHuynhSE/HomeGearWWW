package iuh.fit.demoprj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        businessMetrics.orderCreated("COD");
        businessMetrics.paymentAttemptCreated("VNPAY");
        businessMetrics.ipnOutcome("success");
        businessMetrics.ordersExpired(2);

        assertEquals(1.0, meterRegistry.get("homegear.orders.created")
                .tag("method", "COD").counter().count());
        assertEquals(1.0, meterRegistry.get("homegear.payments.created")
                .tag("provider", "VNPAY").counter().count());
        assertEquals(1.0, meterRegistry.get("homegear.payments.ipn")
                .tag("outcome", "success").counter().count());
        assertEquals(2.0, meterRegistry.get("homegear.orders.expired").counter().count());
    }
}
