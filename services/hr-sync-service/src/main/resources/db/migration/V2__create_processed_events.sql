-- Events already handled (employee.created), written in the same transaction as their effect: RabbitMQ delivers
-- at least once, so the same event can arrive twice
CREATE TABLE processed_events (
    event_id     UUID                        NOT NULL,
    processed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT processed_events_pkey PRIMARY KEY (event_id)
);
