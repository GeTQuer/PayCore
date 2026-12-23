package com.getquer.paycore.transfer_service;

import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.entity.Transfer;
import com.getquer.paycore.contracts.OperationType;
import com.getquer.paycore.transfer_service.exception.OutboxRegistrationException;
import com.getquer.paycore.transfer_service.outbox.OutboxPublisher;
import com.getquer.paycore.transfer_service.outbox.OutboxRetryScheduler;
import com.getquer.paycore.transfer_service.outbox.OutboxScheduler;
import com.getquer.paycore.transfer_service.outbox.OutboxRetryPublish;
import com.getquer.paycore.transfer_service.outbox.OutboxService;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.service.TransferService;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import jakarta.persistence.EntityManager;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@MockitoBean(types = {OutboxScheduler.class, OutboxRetryScheduler.class})
class OutboxResilienceIntegrationTest {

    @Autowired
    private TransferService transferService;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private OutboxRetryPublish outboxRetryPublish;

    @Autowired
    private TransferRepository transferRepository;

    @MockitoSpyBean
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private KafkaContainer kafkaContainer;

    @SuppressWarnings("rawtypes")
    @MockitoSpyBean
    private KafkaTemplate kafkaTemplate;

    @MockitoSpyBean
    private TransferRepository transferRepositorySpy;

    @BeforeEach
    void setUp() {
        reset(outboxEventRepository, kafkaTemplate, transferRepositorySpy);
        outboxEventRepository.deleteAll();
        transferRepository.deleteAll();
    }

    @Test
    void rollbackTransferWhenOutboxRegistrationFails() {
        UUID operationId = UUID.randomUUID();
        TransferCommand command = new TransferCommand(
                operationId,
                OperationType.DEPOSIT,
                null,
                UUID.randomUUID(),
                new BigDecimal("100.00"), Currency.RUB
        );

        doReturn(0).when(outboxEventRepository).registerEvent(any(), anyString(), anyString());

        assertThrows(OutboxRegistrationException.class, () -> transferService.execute(command, UUID.randomUUID()));

        assertTrue(transferRepository.findById(operationId).isEmpty(),
                "Transfer must be rolled back when Outbox registration fails");
        assertEquals(0, outboxEventRepository.count());
    }

    @Test
    void kafkaUnavailableSchedulesRetryAndSubsequentPublishSucceeds() {
        UUID operationId = UUID.randomUUID();
        TransferCommand command = new TransferCommand(
                operationId,
                OperationType.DEPOSIT,
                null,
                UUID.randomUUID(),
                new BigDecimal("200.00"), Currency.RUB
        );
        transferService.execute(command, UUID.randomUUID());

        CompletableFuture failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("Kafka broker unavailable", new RuntimeException()));
        doReturn(failedFuture).when(kafkaTemplate).send(anyString(), anyString(), anyString());

        outboxPublisher.publish();

        OutboxEvent afterFailure = outboxEventRepository.findAll().getFirst();
        assertEquals(OutboxEventStatus.PENDING, afterFailure.getStatus());
        assertEquals(1, afterFailure.getAttemptCount());
        assertNotNull(afterFailure.getNextRetryAt());
        assertTrue(afterFailure.getNextRetryAt().isAfter(Instant.now().minusSeconds(5)));
        assertNotNull(afterFailure.getLastError());
        assertEquals(TransferStatus.CREATED, transferRepository.findById(operationId).orElseThrow().getStatus());

        // Simulate retry window elapsed and Kafka recovered
        afterFailure.setNextRetryAt(Instant.now().minusSeconds(1));
        outboxEventRepository.save(afterFailure);
        reset(kafkaTemplate);

        outboxRetryPublish.publishRetries();

        OutboxEvent afterRecovery = outboxEventRepository.findById(afterFailure.getEventId()).orElseThrow();
        assertEquals(OutboxEventStatus.PUBLISHED, afterRecovery.getStatus());
        assertEquals(2, afterRecovery.getAttemptCount());
        assertNotNull(afterRecovery.getPublishedAt());
        assertEquals(TransferStatus.IN_PROGRESS, transferRepository.findById(operationId).orElseThrow().getStatus());
    }

    @Test
    void fifthFailureSchedulesAnotherRetryWithoutFinalizingTransfer() {
        UUID operationId = UUID.randomUUID();
        transferRepository.save(Transfer.builder()
                .operationId(operationId)
                .operationType(OperationType.WITHDRAW)
                .senderUuid(UUID.randomUUID())
                .amount(new BigDecimal("75.00"))
                .currency(Currency.RUB)
                .status(TransferStatus.CREATED)
                .attemptCount(0)
                .build());

        OutboxEvent event = outboxEventRepository.save(OutboxEvent.builder()
                .operationId(operationId)
                .topic("payment-commands")
                .payload("{\"operationId\":\"" + operationId + "\"}")
                .status(OutboxEventStatus.PENDING)
                .attemptCount(4)
                .nextRetryAt(Instant.now().minusSeconds(1))
                .build());

        CompletableFuture failedFuture = new CompletableFuture<>();
        failedFuture.completeExceptionally(new ExecutionException("Kafka still down", new RuntimeException()));
        doReturn(failedFuture).when(kafkaTemplate).send(anyString(), anyString(), anyString());

        outboxRetryPublish.publishRetries();

        OutboxEvent pending = outboxEventRepository.findById(event.getEventId()).orElseThrow();
        assertEquals(OutboxEventStatus.PENDING, pending.getStatus());
        assertEquals(5, pending.getAttemptCount());
        assertNotNull(pending.getLastError());
        assertTrue(pending.getNextRetryAt().isAfter(Instant.now()));
        assertTrue(outboxEventRepository.findRetryTransfersToSend().isEmpty());
        assertEquals(TransferStatus.CREATED, transferRepository.findById(operationId).orElseThrow().getStatus());

        pending.setNextRetryAt(Instant.now().minusSeconds(1));
        outboxEventRepository.save(pending);
        reset(kafkaTemplate);
        outboxRetryPublish.publishRetries();

        OutboxEvent published = outboxEventRepository.findById(event.getEventId()).orElseThrow();
        assertEquals(OutboxEventStatus.PUBLISHED, published.getStatus());
        assertEquals(6, published.getAttemptCount());
        assertNull(published.getLastError());
        assertEquals(TransferStatus.IN_PROGRESS, transferRepository.findById(operationId).orElseThrow().getStatus());
    }

    @Test
    void concurrentPollingSkipsLockedRowsViaSkipLocked() throws Exception {
        UUID op1 = UUID.randomUUID();
        UUID op2 = UUID.randomUUID();
        transferRepository.saveAll(List.of(
                Transfer.builder().operationId(op1).operationType(OperationType.DEPOSIT).recipientUuid(UUID.randomUUID())
                        .amount(new BigDecimal("10.00")).status(TransferStatus.CREATED).attemptCount(0).build(),
                Transfer.builder().operationId(op2).operationType(OperationType.DEPOSIT).recipientUuid(UUID.randomUUID())
                        .amount(new BigDecimal("20.00")).status(TransferStatus.CREATED).attemptCount(0).build()
        ));

        OutboxEvent event1 = outboxEventRepository.save(OutboxEvent.builder()
                .operationId(op1).topic("payment-commands").payload("{\"id\":1}")
                .status(OutboxEventStatus.PENDING).attemptCount(0).build());
        OutboxEvent event2 = outboxEventRepository.save(OutboxEvent.builder()
                .operationId(op2).topic("payment-commands").payload("{\"id\":2}")
                .status(OutboxEventStatus.PENDING).attemptCount(0).build());

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch row1Locked = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Void> locker = pool.submit(() -> {
                txTemplate.executeWithoutResult(status -> {
                    entityManager.createNativeQuery(
                                    "SELECT * FROM outbox_events WHERE event_id = :id FOR UPDATE")
                            .setParameter("id", event1.getEventId())
                            .getSingleResult();
                    row1Locked.countDown();
                    try {
                        assertTrue(releaseLock.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                });
                return null;
            });

            assertTrue(row1Locked.await(10, TimeUnit.SECONDS));

            List<OutboxEvent> secondWorkerBatch = txTemplate.execute(
                    status -> outboxEventRepository.findTransfersToSend()
            );

            releaseLock.countDown();
            locker.get(10, TimeUnit.SECONDS);

            assertNotNull(secondWorkerBatch);
            assertEquals(1, secondWorkerBatch.size());
            assertEquals(event2.getEventId(), secondWorkerBatch.getFirst().getEventId());
        }
    }

    @Test
    void rollbackAfterKafkaAckKeepsClaimUntilRetryWindowExpires() {
        UUID operationId = UUID.randomUUID();
        transferService.execute(new TransferCommand(
                operationId,
                OperationType.DEPOSIT,
                null,
                UUID.randomUUID(),
                new BigDecimal("300.00"), Currency.RUB
        ), UUID.randomUUID());

        doThrow(new RuntimeException("Simulated DB failure after Kafka ACK"))
                .when(transferRepositorySpy).markInProgress(operationId);

        var failure = assertThrows(RuntimeException.class, outboxPublisher::publish);
        assertEquals("Simulated DB failure after Kafka ACK", failure.getMessage());

        // The claim committed before Kafka ACK. Only markPublished rolled back.
        OutboxEvent rolledBackEvent = outboxEventRepository.findAll().getFirst();
        assertEquals(OutboxEventStatus.PROCESSING, rolledBackEvent.getStatus());
        assertEquals(1, rolledBackEvent.getAttemptCount());
        assertTrue(rolledBackEvent.getNextRetryAt().isAfter(Instant.now()));
        assertTrue(outboxEventRepository.findTransfersToSend().isEmpty());
        assertTrue(outboxEventRepository.findRetryTransfersToSend().isEmpty());
        assertNull(rolledBackEvent.getPublishedAt());
        assertEquals(TransferStatus.CREATED, transferRepository.findById(operationId).orElseThrow().getStatus());

        // Kafka actually received the message (ACK occurred before DB rollback)
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "rollback-check-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        ))) {
            consumer.subscribe(List.of("payment-commands"));
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
            boolean found = false;
            for (var rec : records) {
                if (operationId.toString().equals(rec.key())) {
                    found = true;
                    break;
                }
            }
            assertTrue(found, "Kafka must have received the ACKed message even though DB rolled back");
        }

        reset(transferRepositorySpy);
        rolledBackEvent.setNextRetryAt(Instant.now().minusSeconds(1));
        outboxEventRepository.save(rolledBackEvent);
        outboxRetryPublish.publishRetries();

        OutboxEvent retried = outboxEventRepository.findById(rolledBackEvent.getEventId()).orElseThrow();
        assertEquals(OutboxEventStatus.PUBLISHED, retried.getStatus());
        assertEquals(2, retried.getAttemptCount());
        assertNull(retried.getNextRetryAt());
        assertNotNull(retried.getPublishedAt());
        assertEquals(TransferStatus.IN_PROGRESS, transferRepository.findById(operationId).orElseThrow().getStatus());
    }
}
