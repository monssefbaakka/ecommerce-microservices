-- The reservation that holds the units of the order in product-service, and the payment that paid it in
-- payment-service: other databases, no foreign key. Both NULL for the orders placed or paid before
ALTER TABLE orders ADD COLUMN reservation_id UUID;
ALTER TABLE orders ADD COLUMN payment_id BIGINT;

-- Reservations asked to product-service for an order not saved yet. Written before the call, deleted with
-- the save of the order: a row left behind (crash, lost answer) is a reservation to release
CREATE TABLE pending_reservations (
    id         UUID                        NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT pending_reservations_pkey PRIMARY KEY (id)
);
