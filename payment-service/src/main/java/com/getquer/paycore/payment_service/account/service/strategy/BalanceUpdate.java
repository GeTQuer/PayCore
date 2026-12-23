package com.getquer.paycore.payment_service.account.service.strategy;

import com.getquer.paycore.payment_service.account.enums.BalanceUpdateResult;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.BalanceLimitExceededException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;

import java.util.UUID;

final class BalanceUpdate {
    private BalanceUpdate() {}

    static void requireUpdated(UUID accountId, BalanceUpdateResult result) {
        switch (result) {
            case UPDATED -> {}
            case NOT_FOUND -> throw new AccountNotFoundException(accountId);
            case NOT_ACTIVE -> throw new AccountNotActiveException(accountId);
            case INSUFFICIENT_FUNDS -> throw new InsufficientFundsException(accountId);
            case BALANCE_LIMIT_EXCEEDED -> throw new BalanceLimitExceededException(accountId);
        }
    }
}
