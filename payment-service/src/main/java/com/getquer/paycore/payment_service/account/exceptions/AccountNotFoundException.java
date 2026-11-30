package com.getquer.paycore.payment_service.account.exceptions;

import java.util.UUID;

public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(UUID uuid) {
        super("Account %s was not found".formatted(uuid));
    }
}
