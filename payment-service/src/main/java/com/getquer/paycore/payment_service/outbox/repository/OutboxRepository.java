package com.getquer.paycore.payment_service.outbox.repository;


import org.jspecify.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OutboxRepository {

    Optional<OutboxEntity> registerEvent(UUID eventId, UUID operationId, String status, @Nullable String errorCode);

    Optional<OutboxEntity> findByOperationId(UUID operationId);

    List<OutboxEntity> findToPublish();

    int markPublishedAt(UUID eventId, @Nullable OffsetDateTime lockedUntil);


}
