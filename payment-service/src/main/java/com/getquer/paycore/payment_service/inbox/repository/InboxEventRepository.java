package com.getquer.paycore.payment_service.inbox.repository;

import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InboxEventRepository {

    public boolean isPayloadIdentical(UUID eventId, String payload);

    int markProcessing(UUID eventId);

    int markProcessed(UUID eventId);

    int markFailed(UUID eventId);

    Optional<InboxEventStatus> recordFailure(UUID eventId, String error, boolean permanent);

    List<InboxEvent> findToRetry();

    int saveIfAbsent(InboxEvent event);

    Optional<InboxEvent> findByEventId(UUID eventId);

    List<InboxEvent> findByOperationId(UUID operationId);
}
