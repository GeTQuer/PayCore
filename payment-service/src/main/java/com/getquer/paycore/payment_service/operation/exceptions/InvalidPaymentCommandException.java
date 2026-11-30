package com.getquer.paycore.payment_service.operation.exceptions;

public class InvalidPaymentCommandException extends RuntimeException {

    public InvalidPaymentCommandException(String message) {
        super(message);
    }
}
