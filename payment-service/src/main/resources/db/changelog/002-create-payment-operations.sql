--liquibase formatted sql

--changeset paycore:002
CREATE TABLE payment_operations (
    id UUID PRIMARY KEY,
    type VARCHAR(16) NOT NULL,
    source_account_id UUID REFERENCES accounts(id),
    target_account_id UUID REFERENCES accounts(id),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0 AND amount <> 'NaN'::numeric),
    currency VARCHAR(3) NOT NULL CHECK (currency IN ('RUB', 'USD', 'EUR')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT valid_operation_accounts CHECK (
        (type = 'DEPOSIT' AND source_account_id IS NULL AND target_account_id IS NOT NULL)
        OR (type = 'WITHDRAW' AND source_account_id IS NOT NULL AND target_account_id IS NULL)
        OR (type = 'TRANSFER' AND source_account_id IS NOT NULL AND target_account_id IS NOT NULL
            AND source_account_id <> target_account_id)
    )
);
CREATE INDEX payment_operations_source_idx ON payment_operations(source_account_id);
CREATE INDEX payment_operations_target_idx ON payment_operations(target_account_id);
--rollback DROP TABLE payment_operations;
