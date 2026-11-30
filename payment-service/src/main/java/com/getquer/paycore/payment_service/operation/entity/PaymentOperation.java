package com.getquer.paycore.payment_service.operation.entity;

import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import lombok.Builder;
import lombok.Value;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Value
@Builder
public class PaymentOperation {
    UUID operationId;
    UUID senderUuid;
    UUID recipientUuid;
    OperationType operationType;
    BigDecimal amount;
    Currency currency;
    OffsetDateTime createdAt;
}
