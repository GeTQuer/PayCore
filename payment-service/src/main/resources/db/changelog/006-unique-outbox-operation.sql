--liquibase formatted sql

--changeset paycore:006
ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_operation_id_uk UNIQUE (operation_id);

--rollback ALTER TABLE outbox_events DROP CONSTRAINT outbox_events_operation_id_uk;
