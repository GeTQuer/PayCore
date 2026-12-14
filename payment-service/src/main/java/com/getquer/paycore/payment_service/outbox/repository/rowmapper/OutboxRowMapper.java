package com.getquer.paycore.payment_service.outbox.repository.rowmapper;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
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
        String currency = rs.getString("currency");
        String operationType = rs.getString("operation_type");
        return OutboxEntity.builder()
                .eventId(rs.getObject("event_id", UUID.class))
                .operationId(rs.getObject("operation_id", UUID.class))
                .status(PaymentResultStatus.valueOf(rs.getString("status")))
                .publishStatus(OutboxPublishStatus.valueOf(rs.getString("publish_status")))
                .operationType(operationType == null ? null : OperationType.valueOf(operationType))
                .senderOwnerId(rs.getObject("sender_owner_id", UUID.class))
                .recipientOwnerId(rs.getObject("recipient_owner_id", UUID.class))
                .amount(rs.getBigDecimal("amount"))
                .currency(currency == null ? null : Currency.valueOf(currency))
                .errorCode(rs.getString("error_code"))
                .lastError(rs.getString("last_error"))
                .publishedAt(rs.getObject("published_at", OffsetDateTime.class))
                .lockedUntil(rs.getObject("locked_until", OffsetDateTime.class))
                .build();
    }
}
