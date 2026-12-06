package com.getquer.paycore.payment_service.inbox.repository.mapper;

import com.getquer.paycore.payment_service.inbox.entity.InboxEvent;
import com.getquer.paycore.payment_service.inbox.enums.InboxEventStatus;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

public class InboxEventRowMapper implements RowMapper<InboxEvent> {

    @Override
    public InboxEvent mapRow(ResultSet rs, int rowNum) throws SQLException {
        return InboxEvent.builder()
                .eventId(rs.getObject("event_id", UUID.class))
                .operationId(rs.getObject("operation_id", UUID.class))
                .topic(rs.getString("topic"))
                .payload(rs.getString("payload"))
                .status(InboxEventStatus.valueOf(rs.getString("status")))
                .attemptCount(rs.getInt("attempt_count"))
                .nextRetryAt(rs.getObject("next_retry_at", OffsetDateTime.class))
                .receivedAt(rs.getObject("received_at", OffsetDateTime.class))
                .processedAt(rs.getObject("processed_at", OffsetDateTime.class))
                .lastError(rs.getString("last_error"))
                .build();
    }
}
