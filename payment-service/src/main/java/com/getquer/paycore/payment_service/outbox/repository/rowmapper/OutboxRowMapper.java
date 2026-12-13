package com.getquer.paycore.payment_service.outbox.repository.rowmapper;

import com.getquer.paycore.payment_service.outbox.OutboxPublishStatus;
import com.getquer.paycore.payment_service.outbox.PaymentResultStatus;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

public class OutboxRowMapper implements RowMapper<OutboxEntity> {

    @Override
    public OutboxEntity mapRow(ResultSet rs, int rowNum) throws SQLException {
        return OutboxEntity.builder()
                .eventId(rs.getObject("event_id", UUID.class))
                .operationId(rs.getObject("operation_id", UUID.class))
                .status(PaymentResultStatus.valueOf(rs.getString("status")))
                .publishStatus(OutboxPublishStatus.valueOf(rs.getString("publish_status")))
                .lastError(rs.getString("last_error"))
                .publishedAt(rs.getObject("published_at", OffsetDateTime.class))
                .lockedUntil(rs.getObject("locked_until", OffsetDateTime.class))
                .build();
    }
}
