package com.getquer.paycore.payment_service.testing;

import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.account.repository.mapper.AccountRowMapper;
import com.getquer.paycore.payment_service.common.enums.Currency;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

public class AccountFixtures {

    private static final String TEST_DATABASE = "paycore_test";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final AccountRowMapper rowMapper = new AccountRowMapper();

    public AccountFixtures(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Account activeRubZero() {
        return create(BigDecimal.ZERO, Currency.RUB, AccountStatus.ACTIVE);
    }

    public Account activeRub1000() {
        return create(BigDecimal.valueOf(1000), Currency.RUB, AccountStatus.ACTIVE);
    }

    public Account activeRub10000() {
        return create(BigDecimal.valueOf(10000), Currency.RUB, AccountStatus.ACTIVE);
    }

    public Account secondActiveRub() {
        return activeRubZero();
    }

    public Account blockedRub() {
        return create(BigDecimal.ZERO, Currency.RUB, AccountStatus.BLOCKED);
    }

    public Account activeUsd() {
        return create(BigDecimal.ZERO, Currency.USD, AccountStatus.ACTIVE);
    }

    public Account create(BigDecimal balance, Currency currency, AccountStatus status) {
        return transactionTemplate.execute(transaction -> {
            requireTestDatabase();
            return jdbcTemplate.queryForObject("""
                    INSERT INTO accounts (uuid, owner_id, balance, currency, status)
                    VALUES (?, ?, ?, ?, ?)
                    RETURNING uuid, owner_id, balance, currency, status, created_at, updated_at
                    """, rowMapper, UUID.randomUUID(), UUID.randomUUID(), balance, currency.name(), status.name());
        });
    }

    public void clear() {
        transactionTemplate.executeWithoutResult(transaction -> {
            requireTestDatabase();
            jdbcTemplate.execute("""
                    TRUNCATE TABLE outbox_events, inbox_events, payment_operations, accounts
                    """);
        });
    }

    private void requireTestDatabase() {
        String database = jdbcTemplate.queryForObject("""
                SELECT current_database()
                """, String.class);
        if (!TEST_DATABASE.equals(database)) {
            throw new IllegalStateException("Account fixtures require database " + TEST_DATABASE + ", got " + database);
        }
    }
}
