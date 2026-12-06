package com.getquer.paycore.payment_service.inbox.repository;

import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InboxEventRepository {

    public boolean isPayloadIdentical(UUID eventId, String payload);

    int markProcessing(UUID eventId);

    int markProcessed(UUID eventId);

    int saveIfAbsent(InboxEvent event);

    Optional<InboxEvent> findByEventId(UUID eventId);

    List<InboxEvent> findByOperationId(UUID operationId);
}
