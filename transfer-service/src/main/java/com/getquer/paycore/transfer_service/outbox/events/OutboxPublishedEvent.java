package com.getquer.paycore.transfer_service.outbox.events;

import java.util.UUID;

public record OutboxPublishedEvent(
        UUID eventId,
        UUID operationId,
        String topic
) {}
