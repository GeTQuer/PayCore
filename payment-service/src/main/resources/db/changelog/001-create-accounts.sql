--liquibase formatted sql

--changeset paycore:001
CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    currency VARCHAR(3) NOT NULL CHECK (currency IN ('RUB', 'USD', 'EUR')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'BLOCKED')),
    balance NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (balance >= 0 AND balance <> 'NaN'::numeric),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
--rollback DROP TABLE accounts;
