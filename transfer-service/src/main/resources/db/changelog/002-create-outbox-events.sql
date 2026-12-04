--liquibase formatted sql

--changeset transfer-service:002-create-outbox-events
CREATE TABLE outbox_events (
    event_id      UUID PRIMARY KEY,
    operation_id  UUID         NOT NULL REFERENCES transfers (operation_id),
    topic         VARCHAR(255) NOT NULL,
    payload       JSONB        NOT NULL,
    status        VARCHAR(32)  NOT NULL,
    attempt_count INTEGER      NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ,
    last_error    TEXT
);

CREATE INDEX idx_outbox_events_operation_id
    ON outbox_events (operation_id);

CREATE INDEX idx_outbox_events_polling
    ON outbox_events (status, next_retry_at);
