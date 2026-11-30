package com.getquer.paycore.payment_service.account.repository;

import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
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
    public boolean deposit(UUID uuid, BigDecimal amount) {
        return jdbcTemplate.update("""
                UPDATE accounts
                SET balance = balance + ?, updated_at = CURRENT_TIMESTAMP
                WHERE uuid = ?
                  AND status = 'ACTIVE'
                  AND ? > 0
                  AND balance + ? <= 99999999999999999.99
                """, amount, uuid, amount, amount) == 1;
    }

    @Override
    public boolean withdraw(UUID uuid, BigDecimal amount) {
        return jdbcTemplate.update("""
                UPDATE accounts
                SET balance = balance - ?, updated_at = CURRENT_TIMESTAMP
                WHERE uuid = ?
                  AND status = 'ACTIVE'
                  AND balance >= ?
                  AND ? > 0
                """, amount, uuid, amount, amount) == 1;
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
