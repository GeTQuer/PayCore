--liquibase formatted sql

--changeset paycore:011
ALTER TABLE outbox_events ADD COLUMN created_at TIMESTAMPTZ;

-- Approximate enqueue time for pre-migration events from the matching Inbox row.
UPDATE outbox_events o
SET created_at = COALESCE(i.processed_at, i.received_at)
FROM inbox_events i
WHERE i.event_id = o.event_id;

UPDATE outbox_events
SET created_at = COALESCE(published_at, statement_timestamp())
WHERE created_at IS NULL;

ALTER TABLE outbox_events
    ALTER COLUMN created_at SET DEFAULT statement_timestamp(),
    ALTER COLUMN created_at SET NOT NULL;

CREATE INDEX idx_outbox_pending_created_at
    ON outbox_events (created_at, event_id)
    WHERE publish_status = 'PENDING' AND published_at IS NULL;

--rollback DROP INDEX idx_outbox_pending_created_at;
--rollback ALTER TABLE outbox_events DROP COLUMN created_at;
