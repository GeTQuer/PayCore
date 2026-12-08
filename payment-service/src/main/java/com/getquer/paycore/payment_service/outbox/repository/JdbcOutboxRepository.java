package com.getquer.paycore.payment_service.outbox.repository;

import com.getquer.paycore.payment_service.outbox.repository.rowmapper.OutboxRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
                INSERT INTO outbox_events (event_id, operation_id, status)
                VALUES (?, ?, ?)
                ON CONFLICT (operation_id) DO NOTHING
                RETURNING event_id, operation_id, status, last_error, published_at
                """, rowMapper, eventId, operationId, status));
    }

    @Override
    public Optional<OutboxEntity> findByOperationId(UUID operationId) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                SELECT event_id, operation_id, status, last_error, published_at
                FROM outbox_events
                WHERE operation_id = ?
                """, rowMapper, operationId));
    }

    @Override
    public List<OutboxEntity> findToPublish() {
        return jdbcTemplate.query(
                """
                SELECT event_id, operation_id, status, last_error, published_at
                FROM outbox_events
                WHERE published_at IS NULL
                ORDER BY event_id
                LIMIT 20
                FOR UPDATE SKIP LOCKED
                """,
                rowMapper
        );
    }

    @Override
    public int markPublishedAt(UUID eventId) {
        return jdbcTemplate.update(
                """
                     UPDATE outbox_events
                    SET published_at = CURRENT_TIMESTAMP
                    WHERE event_id = ?
                      AND published_at IS NULL
                    
                    """,
                eventId
        );
    }
}
