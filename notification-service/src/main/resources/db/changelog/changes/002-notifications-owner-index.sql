--liquibase formatted sql

--changeset paycore:002-notifications-owner-index
CREATE INDEX notifications_owner_history_idx ON notifications (owner_id, created_at DESC, id DESC);
--rollback DROP INDEX notifications_owner_history_idx;
