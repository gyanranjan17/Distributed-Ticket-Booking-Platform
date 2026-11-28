CREATE TABLE processed_payment_events (
    event_id UUID PRIMARY KEY,
    payment_id BIGINT NOT NULL UNIQUE,
    booking_id BIGINT NOT NULL,
    amount NUMERIC(12,2) NOT NULL,
    transaction_id VARCHAR(100) NOT NULL,
    outcome VARCHAR(30) NOT NULL CHECK (outcome IN ('RECEIVED', 'CONFIRMED', 'REFUND_REQUIRED')),
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX uk_confirmed_payment_per_booking
    ON processed_payment_events (booking_id) WHERE outcome = 'CONFIRMED';
