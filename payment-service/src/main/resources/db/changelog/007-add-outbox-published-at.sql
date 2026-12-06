--liquibase formatted sql

--changeset paycore:007
ALTER TABLE outbox_events
    ADD COLUMN published_at TIMESTAMPTZ DEFAULT NULL;

--rollback ALTER TABLE outbox_events DROP COLUMN published_at;
