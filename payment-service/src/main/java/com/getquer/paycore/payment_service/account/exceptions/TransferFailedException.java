package com.getquer.paycore.payment_service.account.exceptions;

public class TransferFailedException extends RuntimeException {

    public TransferFailedException() {
        super("Transfer could not be completed");
    }
}
