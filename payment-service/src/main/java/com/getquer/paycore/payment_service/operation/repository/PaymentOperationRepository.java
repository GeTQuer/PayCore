package com.getquer.paycore.payment_service.operation.repository;

import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;

import java.util.Optional;
import java.util.UUID;

public interface PaymentOperationRepository {

    boolean registerOperation(PaymentOperation operation);

    Optional<PaymentOperation> findById(UUID operationId);
}
