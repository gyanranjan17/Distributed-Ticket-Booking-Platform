package com.flashseat.payment;

import com.flashseat.payment.event.RefundRequestedEvent;
import com.flashseat.payment.service.RefundService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@org.springframework.test.context.TestPropertySource(properties = "flashseat.security.enabled=false")
@SpringBootTest
@Testcontainers
class RefundIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    RefundService refunds;
    private Long paymentId;

    @BeforeEach
    void setup() {
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        paymentId = jdbc.queryForObject("""
                INSERT INTO payments (booking_id, amount, status, transaction_id, idempotency_key, created_at, updated_at)
                VALUES (42, 100, 'SUCCESS', 'TX-42', 'key-42', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id
                """, Long.class);
    }

    private RefundRequestedEvent event(String amount) {
        return new RefundRequestedEvent(UUID.randomUUID(), "RefundRequested", 1, Instant.now(), paymentId, 42L, new BigDecimal(amount), "TX-42");
    }

    @Test
    void duplicateRequestsRefundOnlyOnce() {
        var event = event("100");
        refunds.refund(event);
        refunds.refund(event);
        refunds.refund(event("100"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM refunds", Integer.class));
        assertEquals("SUCCESS", jdbc.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentId));
    }

    @Test
    void rejectsIncorrectAmount() {
        assertThrows(IllegalArgumentException.class, () -> refunds.refund(event("99")));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM refunds", Integer.class));
    }
}
