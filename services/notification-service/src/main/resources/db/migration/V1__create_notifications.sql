-- One row per event handled, written in the same transaction as the sending of its email: RabbitMQ delivers
-- at least once, the event_id makes a second delivery send nothing. The text of the email is not kept
CREATE TABLE notifications (
    event_id   UUID                        NOT NULL,
    type       VARCHAR(100)                NOT NULL,
    recipient  VARCHAR(150)                NOT NULL,
    subject    VARCHAR(200)                NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT notifications_pkey PRIMARY KEY (event_id)
);

CREATE INDEX idx_notifications_recipient ON notifications (recipient);
