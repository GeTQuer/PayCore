--liquibase formatted sql

--changeset transfer-service:001-create-transfers
CREATE TABLE transfers (
    operation_id   UUID PRIMARY KEY,
    operation_type VARCHAR(32)    NOT NULL,
    sender_uuid    UUID,
    recipient_uuid UUID,
    amount         NUMERIC(19, 2) NOT NULL,
    status         VARCHAR(32)    NOT NULL,
    attempt_count  INTEGER        NOT NULL DEFAULT 0,
    next_retry_at  TIMESTAMPTZ,
    error_message  TEXT,
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE INDEX idx_transfers_status_next_retry_at
    ON transfers (status, next_retry_at);
