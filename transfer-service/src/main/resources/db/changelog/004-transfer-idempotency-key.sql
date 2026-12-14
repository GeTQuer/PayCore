--liquibase formatted sql

--changeset transfer-service:004-transfer-idempotency-key
ALTER TABLE transfers ADD COLUMN idempotency_key UUID;
ALTER TABLE transfers ADD CONSTRAINT transfers_idempotency_key_uk UNIQUE (idempotency_key);

--rollback ALTER TABLE transfers DROP COLUMN idempotency_key;
