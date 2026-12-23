--liquibase formatted sql

--changeset paycore:010
ALTER TABLE outbox_events
    ADD COLUMN operation_type VARCHAR,
    ADD COLUMN sender_owner_id UUID,
    ADD COLUMN recipient_owner_id UUID,
    ADD COLUMN amount NUMERIC,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN error_code VARCHAR;

UPDATE outbox_events o
SET operation_type = i.payload->>'operationType',
    sender_owner_id = s.owner_id,
    recipient_owner_id = r.owner_id,
    amount = (i.payload->>'amount')::numeric,
    currency = COALESCE(i.payload->>'currency', s.currency, r.currency),
    error_code = CASE WHEN o.status = 'FAILED' THEN 'PAYMENT_FAILED' END
FROM inbox_events i
LEFT JOIN accounts s ON s.uuid = (i.payload->>'senderUuid')::uuid
LEFT JOIN accounts r ON r.uuid = (i.payload->>'recipientUuid')::uuid
WHERE i.event_id = o.event_id AND o.published_at IS NULL;

--rollback ALTER TABLE outbox_events DROP COLUMN operation_type, DROP COLUMN sender_owner_id, DROP COLUMN recipient_owner_id, DROP COLUMN amount, DROP COLUMN currency, DROP COLUMN error_code;
