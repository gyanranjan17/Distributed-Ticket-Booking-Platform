CREATE TABLE refunds (
    payment_id BIGINT PRIMARY KEY REFERENCES payments(id),
    request_event_id UUID NOT NULL UNIQUE,
    booking_id BIGINT NOT NULL,
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    refund_reference VARCHAR(100) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL CHECK (status = 'SUCCESS'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
