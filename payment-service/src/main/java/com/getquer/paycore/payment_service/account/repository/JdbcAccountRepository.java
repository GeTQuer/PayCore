package com.getquer.paycore.payment_service.account.repository;

import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.enums.BalanceUpdateResult;
import com.getquer.paycore.payment_service.account.repository.mapper.AccountRowMapper;
import com.getquer.paycore.payment_service.common.enums.Currency;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JdbcAccountRepository implements AccountRepository {

    private final JdbcTemplate jdbcTemplate;
    private final AccountRowMapper rowMapper = new AccountRowMapper();

    @Override
    public Account createAccount(UUID ownerId, Currency currency) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO accounts (uuid, owner_id, currency, status)
                VALUES (?, ?, ?, 'ACTIVE')
                RETURNING uuid, owner_id, balance, currency, status, created_at, updated_at
                """, rowMapper, UUID.randomUUID(), ownerId, currency.name());
    }

    @Override
    public Optional<Account> findAccountByUUID(UUID uuid) {
        return DataAccessUtils.optionalResult(jdbcTemplate.query("""
                SELECT uuid, owner_id, balance, currency, status, created_at, updated_at
                FROM accounts
                WHERE uuid = ?
                """, rowMapper, uuid));
    }

    @Override
    public List<Account> findAccountsByOwnerId(UUID ownerId) {
        return jdbcTemplate.query("""
                SELECT uuid, owner_id, balance, currency, status, created_at, updated_at
                FROM accounts
                WHERE owner_id = ?
                ORDER BY created_at, uuid
                """, rowMapper, ownerId);
    }

    @Override
    public AccountUpdateResult updateStatus(UUID uuid, AccountStatus status) {
        String result = jdbcTemplate.queryForObject("""
                WITH locked AS (
                    SELECT uuid, status
                    FROM accounts
                    WHERE uuid = ?
                    FOR NO KEY UPDATE
                ), changed AS (
                    UPDATE accounts AS account
                    SET status = ?, updated_at = CURRENT_TIMESTAMP
                    FROM locked
                    WHERE account.uuid = locked.uuid AND locked.status <> ?
                    RETURNING account.uuid
                )
                SELECT CASE
                    WHEN EXISTS (SELECT 1 FROM changed) THEN 'UPDATED'
                    WHEN EXISTS (SELECT 1 FROM locked) THEN 'UNCHANGED'
                    ELSE 'NOT_FOUND'
                END
                """, String.class, uuid, status.name(), status.name());
        return AccountUpdateResult.valueOf(result);
    }

    @Override
    public BalanceUpdateResult deposit(UUID uuid, BigDecimal amount) {
        return updateBalance(uuid, amount, false);
    }

    @Override
    public BalanceUpdateResult withdraw(UUID uuid, BigDecimal amount) {
        return updateBalance(uuid, amount, true);
    }

    private BalanceUpdateResult updateBalance(UUID uuid, BigDecimal amount, boolean withdrawal) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Expected a positive amount");
        }
        BigDecimal delta = withdrawal ? amount.negate() : amount;
        String result = jdbcTemplate.queryForObject("""
                WITH locked AS (
                    SELECT uuid, status, balance + ? AS new_balance
                    FROM accounts
                    WHERE uuid = ?
                    FOR NO KEY UPDATE
                ), changed AS (
                    UPDATE accounts AS account
                    SET balance = locked.new_balance, updated_at = CURRENT_TIMESTAMP
                    FROM locked
                    WHERE account.uuid = locked.uuid
                      AND locked.status = 'ACTIVE'
                      AND locked.new_balance BETWEEN 0 AND 99999999999999999.99
                    RETURNING account.uuid
                )
                SELECT CASE
                    WHEN EXISTS (SELECT 1 FROM changed) THEN 'UPDATED'
                    WHEN NOT EXISTS (SELECT 1 FROM locked) THEN 'NOT_FOUND'
                    WHEN (SELECT status FROM locked) <> 'ACTIVE' THEN 'NOT_ACTIVE'
                    WHEN (SELECT new_balance FROM locked) < 0 THEN 'INSUFFICIENT_FUNDS'
                    ELSE 'BALANCE_LIMIT_EXCEEDED'
                END
                """, String.class, delta, uuid);
        return BalanceUpdateResult.valueOf(result);
    }

    @Override
    public List<Account> findAccountsForUpdate(UUID senderUuid, UUID recipientUuid) {
        return jdbcTemplate.query("""
                SELECT uuid, owner_id, balance, currency, status, created_at, updated_at
                FROM accounts
                WHERE uuid IN (?, ?)
                ORDER BY uuid
                FOR NO KEY UPDATE
                """, rowMapper, senderUuid, recipientUuid);
    }
}
