package com.getquer.paycore.payment_service.inbox.repository;

import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import com.getquer.paycore.payment_service.inbox.repository.mapper.InboxEventRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcInboxEventRepository implements InboxEventRepository {

    private final JdbcTemplate jdbcTemplate;
    private final InboxEventRowMapper rowMapper =
            new InboxEventRowMapper();

    @Override
    public int markProcessing(UUID eventId){
        String sql =
                """
                UPDATE inbox_events
                SET status =  'PROCESSING'
                WHERE event_id = ? and status = 'PENDING'
                and (
                    next_retry_at is null 
                    or
                    next_retry_at <= current_timestamp
                )
                """;
        return jdbcTemplate.update(sql,eventId);
    }

    @Override
    public int markProcessed(UUID eventId) {
        String sql = """
            UPDATE inbox_events
            SET status = 'PROCESSED',
                processed_at = CURRENT_TIMESTAMP,
                next_retry_at = NULL,
                last_error = NULL,
                attempt_count = attempt_count + 1
            WHERE event_id = ?
              AND status = 'PROCESSING'
            """;
        return jdbcTemplate.update(sql, eventId);
    }

    @Override
    public Optional<InboxEventStatus> recordFailure(UUID eventId, String error, boolean permanent){
        return DataAccessUtils.optionalResult(jdbcTemplate.query(
                """
                    UPDATE inbox_events
                    SET status =
                            CASE
                                WHEN ? OR attempt_count + 1 >= 5 THEN 'FAILED'
                                ELSE 'PENDING'
                            END,
                        next_retry_at =
                            CASE
                                WHEN ? OR attempt_count + 1 >= 5 THEN NULL
                                ELSE  CURRENT_TIMESTAMP + INTERVAL '5 seconds'
                            END,
                        last_error = ?,
                        attempt_count = attempt_count + 1
                    WHERE event_id = ?
                    and status = 'PENDING'
                    and attempt_count < 5
                    RETURNING status;
                    """,
                (rs, rowNum) -> InboxEventStatus.valueOf(rs.getString("status")),
                permanent, permanent, error, eventId)
        );

    }

    @Override
    public int markFailed(UUID eventId){
        return jdbcTemplate.update(
                """
                    UPDATE inbox_events
                    SET status = 'FAILED', processed_at = CURRENT_TIMESTAMP,
                        next_retry_at = NULL,
                        last_error = NULL,
                        attempt_count = attempt_count + 1
                    WHERE event_id = ?
                    and status = 'PROCESSING';
                    """,
                eventId
        );
    }

    @Override
    public List<InboxEvent> findToRetry(){
        return jdbcTemplate.query(
                """
                    SELECT *
                    FROM inbox_events
                    WHERE status = 'PENDING'
                      AND attempt_count < 5
                      AND (next_retry_at IS NULL OR next_retry_at <= CURRENT_TIMESTAMP)
                    ORDER BY next_retry_at NULLS FIRST, received_at, event_id
                    LIMIT 20
                    """,
                rowMapper
        );
    }



    @Override
    public int saveIfAbsent(InboxEvent event) {
        String sql = """
                INSERT INTO inbox_events (
                    event_id,
                    operation_id,
                    topic,
                    payload,
                    status
                )
                VALUES (?, ?, ?, CAST(? AS JSONB), 'PENDING')
                ON CONFLICT (event_id) DO NOTHING
                """;

        return jdbcTemplate.update(
                sql,
                event.getEventId(),
                event.getOperationId(),
                event.getTopic(),
                event.getPayload()
        );
    }

    @Override
    public Optional<InboxEvent> findByEventId(UUID eventId) {
        String sql = """
                SELECT *
                FROM inbox_events
                WHERE event_id = ?
                """;

        return DataAccessUtils.optionalResult(
                jdbcTemplate.query(sql, rowMapper, eventId)
        );
    }

    @Override
    public List<InboxEvent> findByOperationId(UUID operationId) {
        String sql = """
                SELECT *
                FROM inbox_events
                WHERE operation_id = ?
                ORDER BY received_at, event_id
                """;

        return jdbcTemplate.query(sql, rowMapper, operationId);
    }

    @Override
    public boolean isPayloadIdentical(UUID eventId, String payload) {

        String sql = """
            SELECT EXISTS (
                SELECT 1
                FROM inbox_events
                WHERE event_id = ?
                  AND payload = CAST(? AS JSONB)
            )
            """;

        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject(
                        sql,
                        Boolean.class,
                        eventId,
                        payload
                )
        );
    }
}
