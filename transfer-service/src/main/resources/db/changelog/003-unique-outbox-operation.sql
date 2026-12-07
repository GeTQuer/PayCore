--liquibase formatted sql

--changeset transfer-service:003-unique-outbox-operation
ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_operation_id_uk UNIQUE (operation_id);

DROP INDEX idx_outbox_events_operation_id;

--rollback CREATE INDEX idx_outbox_events_operation_id ON outbox_events (operation_id);
--rollback ALTER TABLE outbox_events DROP CONSTRAINT outbox_events_operation_id_uk;
