package com.getquer.paycore.transfer_service.outbox.events;

import java.util.UUID;

public record OutboxFailedEvent(
        UUID eventId,
        UUID operationId,
        String topic,
        String lastError
) {}

