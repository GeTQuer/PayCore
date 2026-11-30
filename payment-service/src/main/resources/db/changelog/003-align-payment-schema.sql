--liquibase formatted sql

--changeset paycore:003
ALTER TABLE accounts RENAME COLUMN id TO uuid;
ALTER TABLE accounts ADD COLUMN owner_id UUID;
ALTER TABLE accounts ADD COLUMN updated_at TIMESTAMPTZ;
-- Legacy rows had no owner information. Retain one distinct identifier per account.
UPDATE accounts SET owner_id = uuid, updated_at = created_at;
ALTER TABLE accounts ALTER COLUMN owner_id SET NOT NULL;
ALTER TABLE accounts ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE accounts ALTER COLUMN updated_at SET NOT NULL;
CREATE INDEX accounts_owner_idx ON accounts (owner_id);

ALTER TABLE payment_operations RENAME COLUMN id TO operation_id;
ALTER TABLE payment_operations RENAME COLUMN type TO operation_type;
ALTER TABLE payment_operations RENAME COLUMN source_account_id TO sender_uuid;
ALTER TABLE payment_operations RENAME COLUMN target_account_id TO recipient_uuid;
ALTER INDEX payment_operations_source_idx RENAME TO payment_operations_sender_idx;
ALTER INDEX payment_operations_target_idx RENAME TO payment_operations_recipient_idx;
--rollback ALTER INDEX payment_operations_recipient_idx RENAME TO payment_operations_target_idx;
--rollback ALTER INDEX payment_operations_sender_idx RENAME TO payment_operations_source_idx;
--rollback ALTER TABLE payment_operations RENAME COLUMN recipient_uuid TO target_account_id;
--rollback ALTER TABLE payment_operations RENAME COLUMN sender_uuid TO source_account_id;
--rollback ALTER TABLE payment_operations RENAME COLUMN operation_type TO type;
--rollback ALTER TABLE payment_operations RENAME COLUMN operation_id TO id;
--rollback ALTER TABLE accounts DROP COLUMN updated_at, DROP COLUMN owner_id;
--rollback ALTER TABLE accounts RENAME COLUMN uuid TO id;

--changeset paycore:003-currency-function splitStatements:false
CREATE FUNCTION reject_account_currency_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Account currency is immutable' USING ERRCODE = '23514';
END;
$$;
--rollback DROP FUNCTION reject_account_currency_change();

--changeset paycore:003-currency-trigger
CREATE TRIGGER account_currency_immutable
    BEFORE UPDATE OF currency ON accounts
    FOR EACH ROW WHEN (OLD.currency IS DISTINCT FROM NEW.currency)
    EXECUTE FUNCTION reject_account_currency_change();
--rollback DROP TRIGGER account_currency_immutable ON accounts;
