package com.getquer.paycore.payment_service.account.exceptions;

public class SelfTransferException extends RuntimeException {

    public SelfTransferException() {
        super("Sender and recipient must be different accounts");
    }
}
