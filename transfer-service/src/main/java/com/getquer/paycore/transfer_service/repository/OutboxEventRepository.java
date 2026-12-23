package com.getquer.paycore.transfer_service.repository;

import com.getquer.paycore.contracts.PaymentCommandMessage;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO outbox_events (
                event_id, operation_id, topic, payload, status, attempt_count, created_at
            )
            VALUES (
                :#{#msg.eventId()},
                :#{#msg.operationId()},
                :topic,
                CAST(:payload AS jsonb),
                'PENDING',
                0,
                :#{#msg.createdAt()}
            )
            ON CONFLICT (operation_id) DO NOTHING
            """, nativeQuery = true)
    int registerEvent(
            @Param("msg") PaymentCommandMessage message,
            @Param("topic") String topic,
            @Param("payload") String payload
    );

    @Query(
            value = """
                    SELECT *
                    FROM outbox_events
                    WHERE status = 'PENDING'
                      AND next_retry_at IS NULL
                    ORDER BY created_at, event_id
                    LIMIT 20
                    FOR UPDATE SKIP LOCKED
                    """,
            nativeQuery = true
    )
    List<OutboxEvent> findTransfersToSend();

    @Query(
            value = """
                    SELECT *
                    FROM outbox_events
                    WHERE status in ('PENDING','PROCESSING')
                      AND next_retry_at IS NOT NULL
                      AND next_retry_at <= CURRENT_TIMESTAMP
                    ORDER BY next_retry_at, event_id
                    LIMIT 20
                    FOR UPDATE SKIP LOCKED
                    """,
            nativeQuery = true
    )
    List<OutboxEvent> findRetryTransfersToSend();

    @Query(
            value = """
                    SELECT *
                    FROM outbox_events
                    WHERE event_id = :id
                      AND status = 'PROCESSING'
                      AND next_retry_at = :expectedNextRetryAt
                    FOR UPDATE
                    """,
            nativeQuery = true
    )
    Optional<OutboxEvent> findClaimForUpdate(
            @Param("id") UUID id,
            @Param("expectedNextRetryAt") Instant expectedNextRetryAt);


}
