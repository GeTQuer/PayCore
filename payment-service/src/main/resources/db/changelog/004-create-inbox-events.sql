--liquibase formatted sql

--changeset paycore:004
CREATE TABLE inbox_events (
    event_id UUID PRIMARY KEY,
    operation_id UUID NOT NULL,
    topic VARCHAR NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_retry_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    last_error TEXT
);

CREATE INDEX inbox_events_operation_idx ON inbox_events (operation_id);
CREATE INDEX inbox_events_status_retry_idx ON inbox_events (status, next_retry_at);
--rollback DROP TABLE inbox_events;
