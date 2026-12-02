package com.getquer.paycore.payment_service.concurrency;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.account.dto.AccountResponse;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.testing.AccountFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;


@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ConcurrentDepositTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountFixtures accountFixtures;

    @BeforeEach
    void setUp() {
        accountFixtures.clear();
    }

    @Test
    void shouldHandleConcurrentDeposits() {

        Account account = accountFixtures.activeRubZero();

        List<PaymentCommand> commands = new ArrayList<>();

        int operationCount = 100;

        for (int i = 0; i < operationCount; i++) {
            BigDecimal amount = i == 49
                    ? BigDecimal.TEN.negate()
                    : BigDecimal.TEN;

            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.DEPOSIT,
                    null,
                    account.getUuid(),
                    amount
            ));
        }

        List<CompletableFuture<PaymentOperation>> futures = executeConcurrently(commands);

        long successCount = futures.stream()
                .filter(future -> future.state() == Future.State.SUCCESS)
                .count();

        long failedCount = futures.stream()
                .filter(future -> future.state() == Future.State.FAILED)
                .count();

        AccountResponse updatedAccount =
                accountService.findAccountByUUID(account.getUuid());

        BigDecimal expectedBalance = BigDecimal.TEN
                .multiply(BigDecimal.valueOf(commands.size() - 1));

        assertThat(updatedAccount.balance())
                .isEqualByComparingTo(expectedBalance);

        assertThat(successCount).isEqualTo(99);
        assertThat(failedCount).isEqualTo(1);

    }

    @Test
    void shouldCompleteAllConcurrentDepositsSuccessfully() {
        Account account = accountFixtures.activeRubZero();

        int operationCount = 100;
        List<PaymentCommand> commands = new ArrayList<>(operationCount);

        for (int i = 0; i < operationCount; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.DEPOSIT,
                    null,
                    account.getUuid(),
                    BigDecimal.TEN
            ));
        }

        List<CompletableFuture<PaymentOperation>> futures = executeConcurrently(commands);

        long successCount = futures.stream()
                .filter(future -> future.state() == Future.State.SUCCESS)
                .count();

        long failedCount = futures.stream()
                .filter(future -> future.state() == Future.State.FAILED)
                .count();

        long cancelledCount = futures.stream()
                .filter(future -> future.state() == Future.State.CANCELLED)
                .count();

        AccountResponse updatedAccount =
                accountService.findAccountByUUID(account.getUuid());

        BigDecimal expectedBalance = BigDecimal.TEN
                .multiply(BigDecimal.valueOf(operationCount));

        assertThat(successCount).isEqualTo(operationCount);
        assertThat(failedCount).isZero();
        assertThat(cancelledCount).isZero();
        assertThat(updatedAccount.balance())
                .isEqualByComparingTo(expectedBalance);
    }

    private List<CompletableFuture<PaymentOperation>> executeConcurrently(List<PaymentCommand> commands) {
        List<CompletableFuture<PaymentOperation>> futures = new ArrayList<>(commands.size());

        CountDownLatch startLatch = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(16)) {
            for (PaymentCommand currentCommand : commands) {
                CompletableFuture<PaymentOperation> currentOperation = CompletableFuture.supplyAsync(() -> {
                    try {
                        startLatch.await();
                        return accountService.execute(currentCommand);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new CompletionException(e);
                    }
                }, executor);
                futures.add(currentOperation);
            }
            startLatch.countDown();
        }

        CompletableFuture<Void> allTasks = CompletableFuture.allOf(
                futures.toArray(CompletableFuture<?>[]::new)
        );
        allTasks.handle((r, e) -> null).join();

        return futures;
    }
}