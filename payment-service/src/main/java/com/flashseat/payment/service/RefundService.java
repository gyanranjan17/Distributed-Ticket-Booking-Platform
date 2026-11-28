package com.flashseat.payment.service;

import com.flashseat.payment.event.RefundRequestedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefundService {
    private final JdbcTemplate jdbc;

    @Transactional
    public void refund(RefundRequestedEvent event) {
        if (event == null || event.eventId() == null || event.occurredAt() == null
                || !"RefundRequested".equals(event.eventType()) || event.eventVersion() != 1
                || event.paymentId() == null || event.bookingId() == null
                || event.amount() == null || event.amount().signum() <= 0
                || event.transactionId() == null || event.transactionId().isBlank()) {
            throw new IllegalArgumentException("Invalid refund request");
        }
        var valid = jdbc.query("""
                SELECT id FROM payments WHERE id = ? AND booking_id = ? AND amount = ?
                    AND transaction_id = ? AND status = 'SUCCESS' FOR UPDATE
                """, (rs, n) -> rs.getLong(1), event.paymentId(), event.bookingId(), event.amount(), event.transactionId());
        if (valid.isEmpty()) throw new IllegalArgumentException("Refund does not match a successful payment");
        // Local simulation only: the durable record is the simulated refund effect.
        jdbc.update("""
                        INSERT INTO refunds (payment_id, request_event_id, booking_id, amount, refund_reference, status)
                        VALUES (?, ?, ?, ?, ?, 'SUCCESS') ON CONFLICT (payment_id) DO NOTHING
                        """, event.paymentId(), event.eventId(), event.bookingId(), event.amount(),
                "SIM-REFUND-" + event.paymentId());
    }
}
