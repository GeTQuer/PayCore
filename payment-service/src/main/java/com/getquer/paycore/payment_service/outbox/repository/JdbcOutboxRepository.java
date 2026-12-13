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
    public Optional<OutboxEntity> registerEvent(UUID eventId, UUID operationId, String status) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                INSERT INTO outbox_events (event_id, operation_id, status, publish_status)
                VALUES (?, ?, ?, 'PENDING')
                ON CONFLICT (operation_id) DO NOTHING
                RETURNING event_id, operation_id, status, publish_status, last_error, published_at, locked_until
                """, rowMapper, eventId, operationId, status));
    }

    @Override
    public Optional<OutboxEntity> findByOperationId(UUID operationId) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                SELECT event_id, operation_id, status, publish_status, last_error, published_at, locked_until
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
                RETURNING event_id, operation_id, status, publish_status,
                          last_error, published_at, locked_until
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
