package com.getquer.paycore.payment_service.outbox.repository;

import com.getquer.paycore.payment_service.outbox.repository.rowmapper.OutboxRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcOutboxRepository implements OutboxRepository {
    private final JdbcTemplate jdbcTemplate;
    private final OutboxRowMapper rowMapper = new OutboxRowMapper();


    @Override
    public Optional<OutboxEntity> registerEvent(UUID eventId, UUID operationId, String status, String errorCode) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                INSERT INTO outbox_events (
                    event_id, operation_id, status, publish_status, error_code,
                    operation_type, amount, currency, sender_owner_id, recipient_owner_id
                )
                SELECT i.event_id, i.operation_id, ?, 'PENDING', ?,
                       i.payload->>'operationType', (i.payload->>'amount')::numeric,
                       COALESCE(i.payload->>'currency', s.currency, r.currency), s.owner_id, r.owner_id
                FROM inbox_events i
                LEFT JOIN accounts s ON s.uuid = (i.payload->>'senderUuid')::uuid
                LEFT JOIN accounts r ON r.uuid = (i.payload->>'recipientUuid')::uuid
                WHERE i.event_id = ? AND i.operation_id = ?
                ON CONFLICT (operation_id) DO NOTHING
                RETURNING *
                """, rowMapper, status, errorCode, eventId, operationId));
    }

    @Override
    public Optional<OutboxEntity> findByOperationId(UUID operationId) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                SELECT *
                FROM outbox_events
                WHERE operation_id = ?
                """, rowMapper, operationId));
    }

    @Override
    public List<OutboxEntity> findToPublish() {
        return jdbcTemplate.query(
                """
                UPDATE outbox_events
                SET locked_until = CURRENT_TIMESTAMP + INTERVAL '60 seconds'
                WHERE event_id in (
                    SELECT event_id
                    FROM outbox_events
                    WHERE publish_status = 'PENDING' AND published_at IS NULL
                        AND (locked_until is null or locked_until <= current_timestamp)
                    ORDER BY event_id
                    LIMIT 20
                    FOR UPDATE SKIP LOCKED
                )
                RETURNING *
                """,
                rowMapper
        );
    }

    @Override
    public int markPublishedAt(UUID eventId, OffsetDateTime lockedUntil) {
        return jdbcTemplate.update(
                """
                    UPDATE outbox_events
                    SET publish_status = 'PUBLISHED',
                        published_at = CURRENT_TIMESTAMP,
                        locked_until = null
                    WHERE event_id = ?
                      AND publish_status = 'PENDING'
                      AND published_at IS NULL
                      AND locked_until = ?
                    """,
                eventId,
                lockedUntil
        );
    }
}
