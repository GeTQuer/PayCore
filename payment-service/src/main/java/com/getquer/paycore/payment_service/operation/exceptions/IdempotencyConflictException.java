package com.getquer.paycore.payment_service.operation.exceptions;

import java.util.UUID;

public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(UUID operationId) {
        super("Operation ID %s is already used by a different command".formatted(operationId));
    }
}
