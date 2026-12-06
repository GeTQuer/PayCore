--liquibase formatted sql

--changeset paycore:005
CREATE TABLE outbox_events (
    event_id UUID PRIMARY KEY,
    operation_id UUID NOT NULL,
    status VARCHAR NOT NULL CHECK (status IN ('SUCCESS', 'FAILED')),
    last_error TEXT,
    CHECK (status = 'FAILED' OR last_error IS NULL)
);

--rollback DROP TABLE outbox_events;
