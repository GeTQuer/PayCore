package com.getquer.paycore.payment_service.account.exceptions;

import java.util.UUID;

public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(UUID uuid) {
        super("Account %s has insufficient funds".formatted(uuid));
    }
}
