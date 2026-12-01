-- What the simulated card network remembers (CardProcessor), one charge per payment id, used as the idempotency
-- key. A real provider keeps this on its side. VOIDED: refused in advance, a charge that comes later is not made.
-- The card number is never stored
CREATE TABLE card_charges (
    payment_id BIGINT                      NOT NULL,
    amount     NUMERIC(12, 2),
    status     VARCHAR(20)                 NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT card_charges_pkey PRIMARY KEY (payment_id),
    CONSTRAINT card_charges_status_check CHECK (status IN ('ACCEPTED', 'DECLINED', 'VOIDED', 'REFUNDED'))
);
