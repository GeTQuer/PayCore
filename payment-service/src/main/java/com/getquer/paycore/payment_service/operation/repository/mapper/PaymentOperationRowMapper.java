package com.getquer.paycore.payment_service.operation.repository.mapper;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

public class PaymentOperationRowMapper implements RowMapper<PaymentOperation> {

    @Override
    public PaymentOperation mapRow(ResultSet rs, int rowNum) throws SQLException {
        return PaymentOperation.builder()
                .operationId(rs.getObject("operation_id", UUID.class))
                .senderUuid(rs.getObject("sender_uuid", UUID.class))
                .recipientUuid(rs.getObject("recipient_uuid", UUID.class))
                .operationType(OperationType.valueOf(rs.getString("operation_type")))
                .amount(rs.getBigDecimal("amount"))
                .currency(Currency.valueOf(rs.getString("currency")))
                .createdAt(rs.getObject("created_at", OffsetDateTime.class))
                .build();
    }
}
