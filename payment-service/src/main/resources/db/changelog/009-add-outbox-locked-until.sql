--liquibase formatted sql

--changeset paycore:009
ALTER TABLE outbox_events
    ADD COLUMN locked_until TIMESTAMPTZ;

--rollback ALTER TABLE outbox_events DROP COLUMN locked_until;
