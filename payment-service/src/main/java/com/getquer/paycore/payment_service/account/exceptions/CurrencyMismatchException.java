package com.getquer.paycore.payment_service.account.exceptions;

public class CurrencyMismatchException extends RuntimeException {

    public CurrencyMismatchException() {
        super("Sender and recipient currencies must match");
    }
}
