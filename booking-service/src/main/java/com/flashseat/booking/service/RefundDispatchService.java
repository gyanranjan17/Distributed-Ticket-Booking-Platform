package com.flashseat.booking.service;

import com.flashseat.booking.event.RefundRequestedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "booking.refund-dispatch.enabled", havingValue = "true")
public class RefundDispatchService {
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;

    @Scheduled(fixedDelayString = "${booking.refund-dispatch.delay-ms:2000}")
    public void dispatch() {
        for (int i = 0; i < 100; i++) {
            UUID token = UUID.randomUUID();
            var events = jdbc.query("""
                    WITH candidate AS (
                        SELECT event_id FROM processed_payment_events
                        WHERE outcome = 'REFUND_REQUIRED' AND refund_published_at IS NULL
                          AND refund_next_attempt_at <= clock_timestamp()
                          AND (refund_lease_until IS NULL OR refund_lease_until <= clock_timestamp())
                        ORDER BY refund_next_attempt_at, event_id LIMIT 1 FOR UPDATE SKIP LOCKED
                    )
                    UPDATE processed_payment_events p SET refund_claim_token = ?,
                        refund_lease_until = clock_timestamp() + interval '90 seconds'
                    FROM candidate c WHERE p.event_id = c.event_id
                    RETURNING p.*
                    """, (rs, n) -> new RefundRequestedEvent(
                    rs.getObject("event_id", UUID.class), "RefundRequested", 1,
                    rs.getTimestamp("processed_at").toInstant(), rs.getLong("payment_id"),
                    rs.getLong("booking_id"), rs.getBigDecimal("amount"), rs.getString("transaction_id")), token);
            if (events.isEmpty()) return;
            var event = events.getFirst();
            try {
                kafka.send("booking-events", event.bookingId().toString(), mapper.writeValueAsString(event))
                        .get(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                log.warn("Refund dispatch failed for payment {}", event.paymentId(), ex);
                jdbc.update("""
                        UPDATE processed_payment_events SET refund_claim_token = NULL, refund_lease_until = NULL,
                            refund_next_attempt_at = clock_timestamp() + interval '10 seconds'
                        WHERE event_id = ? AND refund_claim_token = ?
                        """, event.eventId(), token);
                continue;
            }
            jdbc.update("""
                    UPDATE processed_payment_events SET refund_published_at = clock_timestamp(),
                        refund_claim_token = NULL, refund_lease_until = NULL
                    WHERE event_id = ? AND refund_claim_token = ?
                    """, event.eventId(), token);
        }
    }
}
