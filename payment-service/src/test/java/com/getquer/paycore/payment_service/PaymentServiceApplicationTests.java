package com.getquer.paycore.payment_service;

import com.getquer.paycore.payment_service.account.enums.AccountStatus;
import com.getquer.paycore.payment_service.common.enums.Currency;
import com.getquer.paycore.payment_service.testing.AccountFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@ResourceLock("paycore_test")
class PaymentServiceApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AccountFixtures fixtures;

    @Autowired
    private MockMvc mvc;

    @AfterEach
    void clearFixtures() {
        fixtures.clear();
    }

    @Test
    void appliesLiquibaseMigrationsAndServesPayments() throws Exception {
        assertThat(jdbcTemplate.queryForObject("""
                SELECT current_database()
                """, String.class)).isEqualTo("paycore_test");
        assertThat(jdbcTemplate.queryForList("""
                SELECT id FROM databasechangelog WHERE author = 'paycore'
                """, String.class)).contains("001", "002", "003", "003-currency-trigger");

        var sender = fixtures.activeRubZero();
        var recipient = fixtures.secondActiveRub();
        UUID depositId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();

        postJson("/api/v1/accounts", """
                {"ownerId": "%s", "currency": "EUR"}
                """.formatted(sender.getOwnerId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(get("/api/v1/accounts").param("ownerId", sender.getOwnerId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        String deposit = """
                {"operationId": "%s", "recipientUuid": "%s", "amount": 25.00}
                """.formatted(depositId, sender.getUuid());
        postJson("/api/v1/operations/deposit", deposit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
        postJson("/api/v1/operations/transfer", """
                {"operationId": "%s", "senderUuid": "%s", "recipientUuid": "%s", "amount": 10}
                """.formatted(transferId, sender.getUuid(), recipient.getUuid()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationType").value("TRANSFER"));
        postJson("/api/v1/operations/withdraw", """
                {"operationId": "%s", "senderUuid": "%s", "amount": 3}
                """.formatted(UUID.randomUUID(), recipient.getUuid()))
                .andExpect(status().isOk());

        for (String result : new String[]{"UPDATED", "UNCHANGED"}) {
            mvc.perform(patch("/api/v1/accounts/{accountId}/status", sender.getUuid())
                            .contentType(MediaType.APPLICATION_JSON).content("""
                                    {"status": "BLOCKED"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.result").value(result));
        }
        postJson("/api/v1/operations/deposit", deposit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationId").value(depositId.toString()));
        mvc.perform(get("/api/v1/operations/{operationId}", transferId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(10));
        assertBalance(sender.getUuid(), 15);
        assertBalance(recipient.getUuid(), 7);
    }

    @Test
    void rollsBackDebitAndHistoryWhenCreditIsRejected() throws Exception {
        var sender = fixtures.activeRub1000();
        var recipient = fixtures.create(new BigDecimal("99999999999999999.99"), Currency.RUB, AccountStatus.ACTIVE);
        UUID operationId = UUID.randomUUID();

        postJson("/api/v1/operations/transfer", """
                {"operationId": "%s", "senderUuid": "%s", "recipientUuid": "%s", "amount": 1}
                """.formatted(operationId, sender.getUuid(), recipient.getUuid()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BALANCE_LIMIT_EXCEEDED"));
        mvc.perform(get("/api/v1/operations/{operationId}", operationId))
                .andExpect(status().isNotFound());
        assertBalance(sender.getUuid(), 1000);
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assertBalance(UUID accountId, int balance) throws Exception {
        mvc.perform(get("/api/v1/accounts/{accountId}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(balance));
    }
}
