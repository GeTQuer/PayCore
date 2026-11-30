package com.getquer.paycore.payment_service.operation.exceptions;

import java.util.UUID;

public class OperationNotFoundException extends RuntimeException {

    public OperationNotFoundException(UUID operationId) {
        super("Operation %s was not found".formatted(operationId));
    }
}
