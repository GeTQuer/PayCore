--liquibase formatted sql

--changeset paycore:001-create-notifications-table
CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    operation_id UUID NOT NULL,
    owner_id UUID NOT NULL,
    notification_type VARCHAR(50) NOT NULL,
    message TEXT NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    UNIQUE (event_id, owner_id, notification_type)
);
--rollback DROP TABLE notifications;
