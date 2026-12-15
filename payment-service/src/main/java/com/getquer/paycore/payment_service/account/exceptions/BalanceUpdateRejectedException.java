package com.getquer.paycore.payment_service.account.exceptions;

import java.util.UUID;

public class BalanceUpdateRejectedException extends RuntimeException {

    protected BalanceUpdateRejectedException(String message) {
        super(message);
    }

    public BalanceUpdateRejectedException(UUID uuid) {
        super("Balance update was rejected for account %s".formatted(uuid));
    }
}
