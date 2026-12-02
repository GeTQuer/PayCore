package com.getquer.paycore.payment_service.concurrency;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.TestcontainersConfiguration;
import com.getquer.paycore.payment_service.account.entity.Account;
import com.getquer.paycore.payment_service.account.exceptions.BalanceUpdateRejectedException;
import com.getquer.paycore.payment_service.account.repository.JdbcAccountRepository;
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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;


@SpringBootTest
@Import(TestcontainersConfiguration.class)
public class ConcurrentWithdrawTest {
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
    void shouldPreventConcurrentOverspending() {

        Account account = accountFixtures.activeRub1000();

        List<CompletableFuture<PaymentOperation>> futures = new ArrayList<>();
        List<PaymentCommand> commands = new ArrayList<>();
        for (int i = 0; i < 100; i++){
            PaymentCommand paymentCommand = new PaymentCommand(
                    UUID.randomUUID(),
                    OperationType.WITHDRAW,
                    account.getUuid(),
                    null,
                    new BigDecimal("20")
            );
            commands.add(paymentCommand);
        }


        CountDownLatch readyLathc = new CountDownLatch(16);
        CountDownLatch startLatch = new CountDownLatch(1);
        try(ExecutorService executors = Executors.newFixedThreadPool(16)){
            for (PaymentCommand paymentCommand: commands){
                CompletableFuture<PaymentOperation> task = CompletableFuture.supplyAsync(() -> {
                    try{
                        readyLathc.countDown();
                        startLatch.await();
                        return accountService.execute(paymentCommand);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                },executors);
                futures.add(task);
            }
            readyLathc.await();
            startLatch.countDown();

            CompletableFuture.allOf(
                    futures.toArray(new CompletableFuture<?>[0])
            ).handle((r, e) -> null).join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }

        var result = accountService.findAccountByUUID(account.getUuid());


        List<PaymentOperation> successOperations = futures.stream()
                .filter(f -> f.state() == Future.State.SUCCESS)
                .map(CompletableFuture::resultNow)
                .toList();

        List<Throwable> failedOperations = futures.stream()
                .filter(f -> f.state() == Future.State.FAILED)
                .map(CompletableFuture::exceptionNow)
                .toList();

        Map<Class<?>, Long> errorsByType = failedOperations.stream()
                .collect(Collectors.groupingBy(
                        Throwable::getClass,
                        Collectors.counting()
                ));


        for (int i = 0; i < commands.size(); i++) {
            PaymentCommand command = commands.get(i);

            CompletableFuture<PaymentOperation> future = futures.get(i);

             var persistedOperation =
                    jdbcPaymentOperationRepository.findById(
                            command.operationId()
                    );
            if (future.isCompletedExceptionally()) {
                assertThat(persistedOperation).isEmpty();
            } else {
                assertThat(persistedOperation).isPresent();
            }
        }

        assertThat(result.balance())
                .isEqualByComparingTo(BigDecimal.ZERO);

        BigDecimal totalWithdrawn = successOperations.stream()
                .map(PaymentOperation::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(totalWithdrawn)
                .isEqualByComparingTo(new BigDecimal("1000"));

        assertThat(result.balance()).isEqualByComparingTo(new BigDecimal("0"));

        assertThat(successOperations).hasSize(50);
        assertThat(failedOperations).hasSize(50);

        assertThat(errorsByType)
                .containsExactlyEntriesOf(
                        Map.of(BalanceUpdateRejectedException.class, 50L)
                );
    }
}
