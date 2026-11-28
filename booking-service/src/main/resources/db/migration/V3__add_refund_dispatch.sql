ALTER TABLE processed_payment_events ADD COLUMN refund_published_at TIMESTAMPTZ;
ALTER TABLE processed_payment_events ADD COLUMN refund_claim_token UUID;
ALTER TABLE processed_payment_events ADD COLUMN refund_lease_until TIMESTAMPTZ;
ALTER TABLE processed_payment_events ADD COLUMN refund_next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
CREATE INDEX idx_pending_refund_dispatch ON processed_payment_events (refund_next_attempt_at, event_id)
WHERE outcome = 'REFUND_REQUIRED' AND refund_published_at IS NULL;
