-- One row per reservation asked by order-service, which chooses the id. Asked again with the same id,
-- nothing is taken or given back a second time. A RELEASED row without items is a reservation released
-- before it arrived: it is refused if it arrives later.
CREATE TABLE stock_reservations (
    id         UUID                        NOT NULL,
    status     VARCHAR(20)                 NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT stock_reservations_pkey PRIMARY KEY (id),
    CONSTRAINT stock_reservations_status_check CHECK (status IN ('RESERVED', 'RELEASED'))
);

-- What was taken, with the name and price of that moment: the same answer if asked again.
-- No foreign key to products: a product can be deleted while an order still holds some of it
CREATE TABLE stock_reservation_items (
    reservation_id UUID           NOT NULL,
    position       INTEGER        NOT NULL,
    product_id     BIGINT         NOT NULL,
    name           VARCHAR(150)   NOT NULL,
    price          NUMERIC(10, 2) NOT NULL,
    quantity       INTEGER        NOT NULL,
    CONSTRAINT stock_reservation_items_pkey PRIMARY KEY (reservation_id, position),
    CONSTRAINT stock_reservation_items_reservation_fkey FOREIGN KEY (reservation_id) REFERENCES stock_reservations (id)
);
