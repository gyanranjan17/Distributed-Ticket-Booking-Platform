package com.flashseat.booking.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RefundRequestedEvent(UUID eventId, String eventType, int eventVersion,
                                   Instant occurredAt, Long paymentId, Long bookingId, BigDecimal amount,
                                   String transactionId) {
}
