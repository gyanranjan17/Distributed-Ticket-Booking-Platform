package com.flashseat.booking.service;

import com.flashseat.booking.event.PaymentSucceededEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PaymentEventService {
    private final JdbcTemplate jdbc;
    private final BookingService bookingService;

    @Transactional
    public void process(PaymentSucceededEvent event) {
        validate(event);
        int inserted = jdbc.update("""
                        INSERT INTO processed_payment_events
                            (event_id, payment_id, booking_id, amount, transaction_id, outcome)
                        VALUES (?, ?, ?, ?, ?, 'RECEIVED') ON CONFLICT DO NOTHING
                        """, event.eventId(), event.paymentId(), event.bookingId(),
                event.amount(), event.transactionId());
        if (inserted == 0) {
            Integer matches = jdbc.queryForObject("""
                            SELECT count(*) FROM processed_payment_events
                            WHERE payment_id = ? AND booking_id = ? AND amount = ? AND transaction_id = ?
                            """, Integer.class, event.paymentId(), event.bookingId(),
                    event.amount(), event.transactionId());
            if (matches == null || matches != 1) {
                throw new IllegalArgumentException("Conflicting payment event: " + event.eventId());
            }
            return;
        }

        // Serialize confirmation against cancellation and expiration for this booking.
        var eligible = jdbc.query("""
                SELECT status = 'PENDING' AND expires_at > (clock_timestamp() AT TIME ZONE 'UTC')
                       AND amount = ? AS eligible
                FROM bookings WHERE id = ? FOR UPDATE
                """, (rs, row) -> rs.getBoolean("eligible"), event.amount(), event.bookingId());
        String outcome = "REFUND_REQUIRED";
        if (!eligible.isEmpty() && eligible.getFirst()) {
            bookingService.confirmBooking(event.bookingId());
            outcome = "CONFIRMED";
        }
        // Persist rejected payments for the compensation worker in the next feature.
        jdbc.update("UPDATE processed_payment_events SET outcome = ? WHERE event_id = ?",
                outcome, event.eventId());
    }

    private void validate(PaymentSucceededEvent event) {
        if (event == null || event.eventId() == null || event.occurredAt() == null
                || !"PaymentSucceeded".equals(event.eventType()) || event.eventVersion() != 1
                || event.paymentId() == null || event.paymentId() <= 0
                || event.bookingId() == null || event.bookingId() <= 0
                || event.amount() == null || event.amount().signum() <= 0
                || event.amount().stripTrailingZeros().scale() > 2
                || event.amount().compareTo(new java.math.BigDecimal("9999999999.99")) > 0
                || event.transactionId() == null || event.transactionId().isBlank()
                || event.transactionId().length() > 100) {
            throw new IllegalArgumentException("Invalid PaymentSucceeded event");
        }
    }
}
