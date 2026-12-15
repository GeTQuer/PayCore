package com.getquer.paycore.payment_service.account.repository;

import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.enums.BalanceUpdateResult;
import com.getquer.paycore.payment_service.common.enums.Currency;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository {

    Account createAccount(UUID ownerId, Currency currency);

    Optional<Account> findAccountByUUID(UUID uuid);

    List<Account> findAccountsByOwnerId(UUID ownerId);

    AccountUpdateResult updateStatus(UUID uuid, AccountStatus status);

    BalanceUpdateResult deposit(UUID uuid, BigDecimal amount);

    BalanceUpdateResult withdraw(UUID uuid, BigDecimal amount);

    List<Account> findAccountsForUpdate(UUID senderUuid, UUID recipientUuid);
}
