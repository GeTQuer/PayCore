package com.getquer.paycore.payment_service.outbox.repository;


import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OutboxRepository {

    Optional<OutboxEntity> registerEvent(UUID eventId, UUID operationId, String status);

    Optional<OutboxEntity> findByOperationId(UUID operationId);

    List<OutboxEntity> findToPublish();

    int markPublishedAt(UUID eventId);


}
