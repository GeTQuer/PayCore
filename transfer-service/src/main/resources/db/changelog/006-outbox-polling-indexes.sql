--liquibase formatted sql

--changeset transfer-service:006-outbox-polling-indexes
CREATE INDEX idx_outbox_pending_created_at
    ON outbox_events (created_at, event_id)
    WHERE status = 'PENDING' AND next_retry_at IS NULL;

CREATE INDEX idx_outbox_retry
    ON outbox_events (next_retry_at, event_id)
    WHERE status IN ('PENDING', 'PROCESSING') AND next_retry_at IS NOT NULL;

--rollback DROP INDEX idx_outbox_retry;
--rollback DROP INDEX idx_outbox_pending_created_at;
