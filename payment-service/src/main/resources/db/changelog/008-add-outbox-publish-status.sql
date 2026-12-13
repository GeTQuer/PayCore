--liquibase formatted sql

--changeset paycore:008
ALTER TABLE outbox_events
    ADD COLUMN publish_status VARCHAR NOT NULL DEFAULT 'PENDING';

UPDATE outbox_events
SET publish_status = 'PUBLISHED'
WHERE published_at IS NOT NULL;

ALTER TABLE outbox_events
    ADD CONSTRAINT outbox_events_publish_status_chk
        CHECK (publish_status IN ('PENDING', 'PUBLISHED')),
    ADD CONSTRAINT outbox_events_published_at_consistency_chk
        CHECK ((publish_status = 'PUBLISHED') = (published_at IS NOT NULL));

--rollback ALTER TABLE outbox_events DROP CONSTRAINT outbox_events_published_at_consistency_chk;
--rollback ALTER TABLE outbox_events DROP CONSTRAINT outbox_events_publish_status_chk;
--rollback ALTER TABLE outbox_events DROP COLUMN publish_status;
