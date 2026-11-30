-- A payment is recorded before the card is charged (INITIATED), then settled: SUCCEEDED, DECLINED, or FAILED when
-- it turns out the card was never charged. REFUNDED: charged for an order that could not be paid any more
ALTER TABLE payments DROP CONSTRAINT payments_status_check;
ALTER TABLE payments ADD CONSTRAINT payments_status_check
    CHECK (status IN ('INITIATED', 'SUCCEEDED', 'DECLINED', 'FAILED', 'REFUNDED'));

-- Last guard against charging an order twice, behind the advisory lock
CREATE UNIQUE INDEX idx_payments_one_active_per_order ON payments (order_id) WHERE status IN ('INITIATED', 'SUCCEEDED');

-- The payments left INITIATED by a crash (PaymentRecovery)
CREATE INDEX idx_payments_initiated ON payments (created_at) WHERE status = 'INITIATED';
