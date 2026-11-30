package com.getquer.paycore.payment_service.account.exceptions;

public class InvalidAmountException extends RuntimeException {

    public InvalidAmountException() {
        super("Amount must be positive, less than 100000000000000000 and have at most two decimal places");
    }
}
