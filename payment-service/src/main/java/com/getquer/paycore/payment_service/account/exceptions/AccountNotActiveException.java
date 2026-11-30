package com.getquer.paycore.payment_service.account.exceptions;

import java.util.UUID;

public class AccountNotActiveException extends RuntimeException {

    public AccountNotActiveException(UUID uuid) {
        super("Account %s is blocked".formatted(uuid));
    }
}
