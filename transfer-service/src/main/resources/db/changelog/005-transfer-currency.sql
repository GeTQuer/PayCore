--liquibase formatted sql

--changeset transfer-service:005-transfer-currency
ALTER TABLE transfers ADD COLUMN currency VARCHAR(3)
    CHECK (currency IN ('RUB', 'USD', 'EUR'));

--rollback ALTER TABLE transfers DROP COLUMN currency;
