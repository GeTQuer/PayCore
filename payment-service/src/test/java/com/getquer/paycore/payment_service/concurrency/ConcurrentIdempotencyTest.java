package com.getquer.paycore.payment_service.concurrency;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.entity.PaymentOperation;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.repository.JdbcPaymentOperationRepository;
import com.getquer.paycore.payment_service.testing.AccountFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
public class ConcurrentIdempotencyTest {
    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountFixtures accountFixtures;
    @Autowired
    private JdbcAccountRepository jdbcAccountRepository;
    @Autowired
    private JdbcPaymentOperationRepository jdbcPaymentOperationRepository;

    @BeforeEach
    void setUp() {
        accountFixtures.clear();
    }

    @Test
    void shouldRejectConflictingConcurrentOperations() {

        Account account = accountFixtures.activeRubZero();


        UUID uuid = UUID.randomUUID();
        PaymentCommand firstCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("10")
        );
        PaymentCommand secondCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("20")
        );


        List<CompletableFuture<PaymentOperation>> futures = new ArrayList<>(2);


        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)){
            CompletableFuture<PaymentOperation> first =
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            readyLatch.countDown();
                            startLatch.await();

                            return accountService.execute(firstCommand);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new CompletionException(e);
                        }
                    }, executor);
            CompletableFuture<PaymentOperation> second =
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            readyLatch.countDown();
                            startLatch.await();

                            return accountService.execute(secondCommand);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new CompletionException(e);
                        }
                    }, executor);
            futures.add(second);
            futures.add(first);

            readyLatch.await();
            startLatch.countDown();

            CompletableFuture<Void> all = CompletableFuture.allOf(
                    first,
                    second
            );
            all.handle((r,e)-> null).join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }

        var result = accountService.findAccountByUUID(account.getUuid());

        PaymentOperation savedOperation =
                jdbcPaymentOperationRepository.findById(uuid)
                        .orElseThrow(() -> new AssertionError(
                                "Payment operation was not persisted: " + uuid
                        ));

        Throwable failure = futures.stream()
                .filter(future -> future.state() == Future.State.FAILED)
                .findFirst()
                .orElseThrow()
                .exceptionNow();

        assertThat(failure)
                .isInstanceOf(IdempotencyConflictException.class);

        assertThat(futures)
                .filteredOn(f -> f.state() == Future.State.SUCCESS)
                .hasSize(1);

        assertThat(futures)
                .filteredOn(f -> f.state() == Future.State.FAILED)
                .hasSize(1);

        assertThat(result).isNotNull();

        assertThat(result.balance())
                .isIn(new BigDecimal("10.00"),
                        new BigDecimal("20.00"));

        assertThat(result.balance())
                .isEqualByComparingTo(savedOperation.getAmount());
    }
    @Test
    void shouldThrowIdempotencyExceptionWithoutConcurrent() {
        Account account = accountFixtures.activeRub1000();

        UUID uuid = UUID.randomUUID();
        PaymentCommand firstCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("10")
        );
        PaymentCommand secondCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("10")
        );

        PaymentOperation firstOperation = accountService.execute(firstCommand);
        PaymentOperation replayedOperation = accountService.execute(secondCommand);

        var result = accountService.findAccountByUUID(account.getUuid());

        PaymentOperation savedOperation =
                jdbcPaymentOperationRepository.findById(uuid)
                        .orElseThrow(() -> new AssertionError(
                                "Payment operation was not persisted: " + uuid
                        ));

        assertThat(replayedOperation.getOperationId()).isEqualTo(firstOperation.getOperationId());
        assertThat(replayedOperation.getAmount()).isEqualByComparingTo(firstOperation.getAmount());
        assertThat(result.balance()).isEqualByComparingTo(new BigDecimal("1010"));
        assertThat(savedOperation.getAmount()).isEqualByComparingTo(firstCommand.amount());
    }

    @Test
    void shouldRejectConflictingSequentialOperation() {
        Account account = accountFixtures.activeRub1000();

        UUID uuid = UUID.randomUUID();
        PaymentCommand firstCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("10")
        );
        PaymentCommand conflictingCommand = new PaymentCommand(
                uuid,
                OperationType.DEPOSIT,
                null,
                account.getUuid(),
                new BigDecimal("20")
        );

        accountService.execute(firstCommand);

        assertThatThrownBy(() -> accountService.execute(conflictingCommand))
                .isInstanceOf(IdempotencyConflictException.class);

        var result = accountService.findAccountByUUID(account.getUuid());

        PaymentOperation savedOperation =
                jdbcPaymentOperationRepository.findById(uuid)
                        .orElseThrow(() -> new AssertionError(
                                "Payment operation was not persisted: " + uuid
                        ));

        assertThat(result.balance()).isEqualByComparingTo(new BigDecimal("1010"));
        assertThat(savedOperation.getAmount()).isEqualByComparingTo(firstCommand.amount());
    }
}
