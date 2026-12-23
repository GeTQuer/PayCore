package com.getquer.paycore.payment_service.account.exceptions;

import java.util.UUID;

public class BalanceLimitExceededException extends BalanceUpdateRejectedException {
    public BalanceLimitExceededException(UUID uuid) {
        super("Balance limit exceeded for account " + uuid);
    }
}
