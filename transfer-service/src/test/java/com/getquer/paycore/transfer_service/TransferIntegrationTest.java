package com.getquer.paycore.transfer_service;

import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.contracts.PaymentCommandMessage;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import com.getquer.paycore.transfer_service.entity.Transfer;
import com.getquer.paycore.contracts.OperationType;
import com.getquer.paycore.transfer_service.outbox.OutboxPublisher;
import com.getquer.paycore.transfer_service.outbox.OutboxRetryScheduler;
import com.getquer.paycore.transfer_service.outbox.OutboxScheduler;
import com.getquer.paycore.transfer_service.outbox.events.OutboxPublishedEvent;
import com.getquer.paycore.transfer_service.outbox.listener.TransferStatusEventListener;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.status.OutboxEventStatus;
import com.getquer.paycore.transfer_service.status.TransferStatus;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@MockitoBean(types = {OutboxScheduler.class, OutboxRetryScheduler.class})
class TransferIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private TransferStatusEventListener transferStatusEventListener;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private KafkaContainer kafkaContainer;

    @Autowired
    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        outboxEventRepository.deleteAll();
        transferRepository.deleteAll();
    }

    @Test
    void rejectsSelfTransferAndConflictingOperationTypeBeforeRegistration() throws Exception {
        UUID sender = UUID.randomUUID();
        String body = """
                {"senderUuid":"%s","recipientUuid":"%s","currency":"RUB","amount":10}
                """;
        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(sender, sender)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted(sender, UUID.randomUUID())
                                .replace("{", "{\"operationType\":\"DEPOSIT\",")))
                .andExpect(status().isBadRequest());
        assertEquals(0, transferRepository.count());
        assertEquals(0, outboxEventRepository.count());
    }

    @Test
    void depositCreatesTransferAndOutboxEventPublishesToKafkaAndMovesToInProgress() throws Exception {
        UUID recipientUuid = UUID.randomUUID();

        String body = """
                {
                  "recipientUuid": "%s",
                  "currency": "RUB",
                  "amount": 250.75
                }
                """.formatted(recipientUuid);

        var deposit = mockMvc.perform(post("/api/v1/transfers/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.operationId").isNotEmpty())
                .andExpect(jsonPath("$.operationType").value("DEPOSIT"))
                .andExpect(jsonPath("$.recipientUuid").value(recipientUuid.toString()))
                .andExpect(jsonPath("$.amount").value(250.75))
                .andExpect(jsonPath("$.status").value("CREATED")).andReturn();
        UUID operationId = responseId(deposit);

        Transfer savedTransfer = transferRepository.findById(operationId).orElseThrow();
        assertEquals(OperationType.DEPOSIT, savedTransfer.getOperationType());
        assertEquals(TransferStatus.CREATED, savedTransfer.getStatus());
        assertEquals(0L, savedTransfer.getVersion());

        List<OutboxEvent> events = outboxEventRepository.findAll();
        assertEquals(1, events.size());
        OutboxEvent outboxEvent = events.getFirst();
        assertEquals(operationId, outboxEvent.getOperationId());
        assertEquals("payment-commands", outboxEvent.getTopic());
        assertEquals(OutboxEventStatus.PENDING, outboxEvent.getStatus());

        PaymentCommandMessage payload = objectMapper.readValue(outboxEvent.getPayload(), PaymentCommandMessage.class);
        assertEquals(outboxEvent.getEventId(), payload.eventId());
        assertEquals(operationId, payload.operationId());
        assertEquals(Currency.RUB, payload.currency());
        assertEquals(Currency.RUB, savedTransfer.getCurrency());
        assertEquals(OperationType.DEPOSIT, payload.operationType());
        assertNull(payload.senderUuid());
        assertEquals(recipientUuid, payload.recipientUuid());
        assertEquals(0, new BigDecimal("250.75").compareTo(payload.amount()));

        outboxPublisher.publish();

        OutboxEvent published = outboxEventRepository.findById(outboxEvent.getEventId()).orElseThrow();
        assertEquals(OutboxEventStatus.PUBLISHED, published.getStatus());
        assertNotNull(published.getPublishedAt());

        Transfer inProgressTransfer = transferRepository.findById(operationId).orElseThrow();
        assertEquals(TransferStatus.IN_PROGRESS, inProgressTransfer.getStatus());
        assertEquals(1L, inProgressTransfer.getVersion());

        mockMvc.perform(get("/api/v1/transfers/{operationId}", operationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-group-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        ))) {
            consumer.subscribe(List.of("payment-commands"));
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
            assertFalse(records.isEmpty());
            boolean found = false;
            for (var rec : records) {
                if (operationId.toString().equals(rec.key())) {
                    PaymentCommandMessage kafkaMsg = objectMapper.readValue(rec.value(), PaymentCommandMessage.class);
                    assertEquals(operationId, kafkaMsg.operationId());
                    assertEquals(OperationType.DEPOSIT, kafkaMsg.operationType());
                    found = true;
                }
            }
            assertTrue(found, "Expected Kafka message for operationId " + operationId);
        }
    }

    @Test
    void withdrawAndTransferAndIdempotencyAndConflictsWorkEndToEnd() throws Exception {
        UUID withdrawKey = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();

        var withdrawal = mockMvc.perform(post("/api/v1/transfers/withdraw")
                        .header("Idempotency-Key", withdrawKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "senderUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 50.00
                                }
                                """.formatted(sender)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.operationType").value("WITHDRAW"))
                .andExpect(jsonPath("$.senderUuid").value(sender.toString())).andReturn();
        UUID withdrawOp = responseId(withdrawal);
        assertNotEquals(withdrawKey, withdrawOp);

        mockMvc.perform(get("/api/v1/transfers/{operationId}", withdrawOp))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationId").value(withdrawOp.toString()))
                .andExpect(jsonPath("$.status").value("CREATED"));

        mockMvc.perform(get("/api/v1/transfers/{operationId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());

        UUID transferKey = UUID.randomUUID();
        String transferBody = """
                {
                  "senderUuid": "%s",
                  "recipientUuid": "%s",
                  "currency": "RUB",
                  "amount": 100.00
                }
                """.formatted(sender, recipient);

        var accepted = mockMvc.perform(post("/api/v1/transfers/transfer")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.operationType").value("TRANSFER")).andReturn();

        // Idempotent retry with different BigDecimal scale (100.0 vs 100.00)
        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "operationType": "TRANSFER",
                                  "senderUuid": "%s",
                                  "recipientUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 100.0
                                }
                                """.formatted(sender, recipient)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.operationId").value(responseId(accepted).toString()));

        assertEquals(2, outboxEventRepository.count());

        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody.replace("RUB", "USD")))
                .andExpect(status().isConflict());

        // Idempotency conflict: different amount
        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "senderUuid": "%s",
                                  "recipientUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 999.00
                                }
                                """.formatted(sender, recipient)))
                .andExpect(status().isConflict());

        // Idempotency conflict: different operation type via /deposit with same key
        mockMvc.perform(post("/api/v1/transfers/deposit")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipientUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 100.00
                                }
                                """.formatted(recipient)))
                .andExpect(status().isConflict());

        // Idempotency conflict: different recipient
        mockMvc.perform(post("/api/v1/transfers/transfer")
                        .header("Idempotency-Key", transferKey.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "senderUuid": "%s",
                                  "recipientUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 100.00
                                }
                                """.formatted(sender, UUID.randomUUID())))
                .andExpect(status().isConflict());
    }

    @Test
    void validationErrorsReturnBadRequest() throws Exception {
        // Negative amount
        mockMvc.perform(post("/api/v1/transfers/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "recipientUuid": "%s",
                                  "currency": "RUB",
                                  "amount": -10.00
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        // Zero amount
        mockMvc.perform(post("/api/v1/transfers/withdraw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "senderUuid": "%s",
                                  "currency": "RUB",
                                  "amount": 0.00
                                }
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());

        // Missing recipientUuid on deposit
        mockMvc.perform(post("/api/v1/transfers/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currency": "RUB",
                                  "amount": 10.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void outboxPollingRespectsStatusNextRetryAtAndBatchLimit() {
        var due = saveEvent(OutboxEventStatus.PENDING, Instant.now().minusSeconds(5));
        saveEvent(OutboxEventStatus.PENDING, Instant.now().plusSeconds(300));
        saveEvent(OutboxEventStatus.PUBLISHED, null);

        for (int i = 0; i < 21; i++) {
            saveEvent(OutboxEventStatus.PENDING, null);
        }

        List<OutboxEvent> toSend = outboxEventRepository.findTransfersToSend();
        assertEquals(20, toSend.size());
        assertTrue(toSend.stream().allMatch(e ->
                e.getStatus() == OutboxEventStatus.PENDING && e.getNextRetryAt() == null));

        var retries = outboxEventRepository.findRetryTransfersToSend();
        assertEquals(1, retries.size());
        assertEquals(due.getEventId(), retries.getFirst().getEventId());
    }

    private OutboxEvent saveEvent(OutboxEventStatus status, Instant nextRetryAt) {
        UUID operationId = UUID.randomUUID();
        transferRepository.save(Transfer.builder()
                .operationId(operationId)
                .operationType(OperationType.DEPOSIT)
                .recipientUuid(UUID.randomUUID())
                .currency(Currency.RUB)
                .amount(BigDecimal.TEN)
                .status(TransferStatus.CREATED)
                .build());
        return outboxEventRepository.save(OutboxEvent.builder()
                .operationId(operationId)
                .topic("payment-commands")
                .payload("{}")
                .status(status)
                .nextRetryAt(nextRetryAt)
                .publishedAt(status == OutboxEventStatus.PUBLISHED ? Instant.now() : null)
                .build());
    }

    @Test
    void statusListenerIsIdempotentWhenTransferAlreadyInProgressOrSuccess() {
        UUID opId = UUID.randomUUID();
        transferRepository.save(Transfer.builder()
                .operationId(opId)
                .operationType(OperationType.DEPOSIT)
                .recipientUuid(UUID.randomUUID())
                .amount(new BigDecimal("30.00"))
                .status(TransferStatus.SUCCESS)
                .attemptCount(1)
                .build());

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertDoesNotThrow(() -> txTemplate.executeWithoutResult(status ->
                transferStatusEventListener.handle(
                        new OutboxPublishedEvent(UUID.randomUUID(), opId, "payment-commands")
                )));
        assertDoesNotThrow(() -> txTemplate.executeWithoutResult(status ->
                transferStatusEventListener.handle(
                        new OutboxPublishedEvent(UUID.randomUUID(), opId, "other-topic")
                )));

        Transfer unchanged = transferRepository.findById(opId).orElseThrow();
        assertEquals(TransferStatus.SUCCESS, unchanged.getStatus());
    }

    private UUID responseId(MvcResult result) throws Exception {
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString())
                .get("operationId").asString());
    }

    @Test
    void concurrentIdenticalRequestsCreateSingleTransferAndOutboxEvent() throws Exception {
        UUID key = UUID.randomUUID();
        UUID operationId = null;
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        String body = """
                {
                  "senderUuid": "%s",
                  "recipientUuid": "%s",
                  "currency": "RUB",
                  "amount": 42.00
                }
                """.formatted(sender, recipient);

        int threads = 5;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                Callable<MvcResult> task = () -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/transfers/transfer")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .header("Idempotency-Key", key.toString())
                                    .content(body))
                            .andReturn();
                };
                futures.add(pool.submit(task));
            }
            ready.await();
            start.countDown();

            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get();
                assertEquals(202, result.getResponse().getStatus());
                if (operationId == null) {
                    operationId = responseId(result);
                }
                assertEquals(operationId, responseId(result));
            }
        }

        assertNotEquals(key, operationId);
        assertEquals(1, transferRepository.count());
        assertEquals(1, outboxEventRepository.count());
        assertEquals(operationId, outboxEventRepository.findAll().getFirst().getOperationId());
    }
}
