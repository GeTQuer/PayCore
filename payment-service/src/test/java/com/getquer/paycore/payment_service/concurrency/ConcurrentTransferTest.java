package com.getquer.paycore.payment_service.concurrency;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.repository.JdbcPaymentOperationRepository;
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
public class ConcurrentTransferTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountFixtures accountFixtures;

    @Autowired
    private JdbcPaymentOperationRepository jdbcPaymentOperationRepository;

    @BeforeEach
    void setUp() {
        accountFixtures.clear();
    }

    @Test
    void shouldHandleConcurrentBidirectionalTransfers() {

        Account firstAccount = accountFixtures.activeRub1000();
        Account secondAccount = accountFixtures.activeRub1000();

        int taskCount = 100;

        List<PaymentCommand> commands = new ArrayList<>(taskCount);

        for (int i = 0; i < taskCount; i++) {
            boolean forward = i % 2 == 0;

            UUID sender = forward
                    ? firstAccount.getUuid()
                    : secondAccount.getUuid();

            UUID recipient = forward
                    ? secondAccount.getUuid()
                    : firstAccount.getUuid();

            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.TRANSFER,
                    sender,
                    recipient,
                    BigDecimal.TEN
            ));
        }

        List<CompletableFuture<PaymentOperation>> futures = executeConcurrently(commands);

        // Проверка количества и состояния задач

        assertThat(futures).hasSize(taskCount);

        assertThat(futures)
                .allSatisfy(future ->
                        assertThat(future.state())
                                .isEqualTo(Future.State.SUCCESS)
                );

        // Получение актуального состояния аккаунтов

        var firstResult = accountService.findAccountByUUID(
                firstAccount.getUuid()
        );

        var secondResult = accountService.findAccountByUUID(
                secondAccount.getUuid()
        );

        assertThat(firstResult).isNotNull();
        assertThat(secondResult).isNotNull();

        // Проверка индивидуальных балансов

        assertThat(firstResult.balance())
                .as("First account balance")
                .isEqualByComparingTo(new BigDecimal("1000"));

        assertThat(secondResult.balance())
                .as("Second account balance")
                .isEqualByComparingTo(new BigDecimal("1000"));

        // Проверка сохранения общей денежной массы

        BigDecimal totalBalance = firstResult.balance()
                .add(secondResult.balance());

        assertThat(totalBalance)
                .as("Total money supply must be preserved")
                .isEqualByComparingTo(new BigDecimal("2000"));

        // Проверка персистентности всех операций

        for (PaymentCommand command : commands) {

            PaymentOperation persistedOperation =
                    jdbcPaymentOperationRepository
                            .findById(command.operationId())
                            .orElseThrow(() -> new AssertionError(
                                    "Operation was not persisted: "
                                            + command.operationId()
                            ));

            assertThat(persistedOperation.getAmount())
                    .isEqualByComparingTo(command.amount());

            assertThat(persistedOperation.getSenderUuid())
                    .isEqualTo(command.senderUuid());

            assertThat(persistedOperation.getRecipientUuid())
                    .isEqualTo(command.recipientUuid());

            assertThat(persistedOperation.getOperationType())
                    .isEqualTo(OperationType.TRANSFER);
        }

        // Проверка общего объема проведенных переводов

        BigDecimal totalTransferred = futures.stream()
                .map(CompletableFuture::resultNow)
                .map(PaymentOperation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(totalTransferred)
                .as("Total transferred amount")
                .isEqualByComparingTo(new BigDecimal("1000"));
    }

    @Test
    void shouldDeduplicateMassConcurrentTransfers() {
        Account firstAccount = accountFixtures.activeRub1000();
        Account secondAccount = accountFixtures.activeRub1000();

        int uniqueOperationCount = 10;
        int duplicatesPerOperation = 10;
        int taskCount = uniqueOperationCount * duplicatesPerOperation;

        List<PaymentCommand> uniqueCommands = new ArrayList<>(uniqueOperationCount);
        for (int i = 0; i < uniqueOperationCount; i++) {
            uniqueCommands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.TRANSFER,
                    firstAccount.getUuid(),
                    secondAccount.getUuid(),
                    BigDecimal.TEN
            ));
        }

        List<PaymentCommand> commands = new ArrayList<>(taskCount);
        for (int i = 0; i < taskCount; i++) {
            commands.add(uniqueCommands.get(i % uniqueOperationCount));
        }

        List<CompletableFuture<PaymentOperation>> futures = executeConcurrently(commands);

        assertThat(futures).hasSize(taskCount);
        assertThat(futures)
                .allSatisfy(future ->
                        assertThat(future.state())
                                .isEqualTo(Future.State.SUCCESS)
                );

        var firstResult = accountService.findAccountByUUID(firstAccount.getUuid());
        var secondResult = accountService.findAccountByUUID(secondAccount.getUuid());

        assertThat(firstResult.balance())
                .as("First account balance after deduplicated transfers")
                .isEqualByComparingTo(new BigDecimal("900"));
        assertThat(secondResult.balance())
                .as("Second account balance after deduplicated transfers")
                .isEqualByComparingTo(new BigDecimal("1100"));
        assertThat(firstResult.balance().add(secondResult.balance()))
                .as("Total money supply must be preserved")
                .isEqualByComparingTo(new BigDecimal("2000"));

        for (PaymentCommand uniqueCommand : uniqueCommands) {
            PaymentOperation persistedOperation = jdbcPaymentOperationRepository
                    .findById(uniqueCommand.operationId())
                    .orElseThrow(() -> new AssertionError(
                            "Operation was not persisted: " + uniqueCommand.operationId()
                    ));
            assertThat(persistedOperation.getAmount())
                    .isEqualByComparingTo(uniqueCommand.amount());
        }
    }

    @Test
    void shouldHandleMixedConcurrentOperations() {
        Account firstAccount = accountFixtures.activeRub1000();
        Account secondAccount = accountFixtures.activeRub1000();

        List<PaymentCommand> commands = new ArrayList<>(100);

        for (int i = 0; i < 30; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.DEPOSIT,
                    null,
                    firstAccount.getUuid(),
                    BigDecimal.TEN
            ));
        }
        for (int i = 0; i < 20; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.WITHDRAW,
                    firstAccount.getUuid(),
                    null,
                    BigDecimal.TEN
            ));
        }
        for (int i = 0; i < 25; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.TRANSFER,
                    firstAccount.getUuid(),
                    secondAccount.getUuid(),
                    BigDecimal.TEN
            ));
        }
        for (int i = 0; i < 15; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.TRANSFER,
                    secondAccount.getUuid(),
                    firstAccount.getUuid(),
                    BigDecimal.TEN
            ));
        }
        for (int i = 0; i < 10; i++) {
            commands.add(new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.DEPOSIT,
                    null,
                    secondAccount.getUuid(),
                    BigDecimal.TEN
            ));
        }

        List<CompletableFuture<PaymentOperation>> futures = executeConcurrently(commands);

        assertThat(futures).hasSize(commands.size());
        assertThat(futures)
                .allSatisfy(future ->
                        assertThat(future.state())
                                .isEqualTo(Future.State.SUCCESS)
                );

        var firstResult = accountService.findAccountByUUID(firstAccount.getUuid());
        var secondResult = accountService.findAccountByUUID(secondAccount.getUuid());

        assertThat(firstResult.balance())
                .as("First account balance after mixed operations")
                .isEqualByComparingTo(new BigDecimal("1000"));
        assertThat(secondResult.balance())
                .as("Second account balance after mixed operations")
                .isEqualByComparingTo(new BigDecimal("1200"));
        assertThat(firstResult.balance().add(secondResult.balance()))
                .as("Total balance after mixed deposits, withdrawals and transfers")
                .isEqualByComparingTo(new BigDecimal("2200"));

        for (PaymentCommand command : commands) {
            PaymentOperation persistedOperation = jdbcPaymentOperationRepository
                    .findById(command.operationId())
                    .orElseThrow(() -> new AssertionError(
                            "Operation was not persisted: " + command.operationId()
                    ));
            assertThat(persistedOperation.getOperationType()).isEqualTo(command.type());
            assertThat(persistedOperation.getSenderUuid()).isEqualTo(command.senderUuid());
            assertThat(persistedOperation.getRecipientUuid()).isEqualTo(command.recipientUuid());
            assertThat(persistedOperation.getAmount()).isEqualByComparingTo(command.amount());
        }
    }

    private List<CompletableFuture<PaymentOperation>> executeConcurrently(List<PaymentCommand> commands) {
        int taskCount = commands.size();
        List<CompletableFuture<PaymentOperation>> futures = new ArrayList<>(taskCount);
        CountDownLatch readyLatch = new CountDownLatch(taskCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(taskCount)) {
            for (PaymentCommand command : commands) {
                CompletableFuture<PaymentOperation> task = CompletableFuture.supplyAsync(() -> {
                    try {
                        readyLatch.countDown();
                        startLatch.await();
                        return accountService.execute(command);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                }, executor);
                futures.add(task);
            }

            try {
                assertThat(readyLatch.await(10, TimeUnit.SECONDS))
                        .as("All workers must be ready")
                        .isTrue();
            } finally {
                startLatch.countDown();
            }

            CompletableFuture.allOf(
                    futures.toArray(new CompletableFuture<?>[0])
            ).orTimeout(30, TimeUnit.SECONDS).join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }

        return futures;
    }
}