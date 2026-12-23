package com.getquer.paycore.payment_service.outbox;

import com.getquer.paycore.contracts.Currency;
import com.getquer.paycore.contracts.OperationType;
import com.getquer.paycore.contracts.PaymentResultStatus;
import com.getquer.paycore.payment_service.outbox.repository.OutboxEntity;
import com.getquer.paycore.payment_service.outbox.repository.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherTest {

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;
    @Mock
    private OutboxRepository outboxRepository;
    @Mock
    private CompletableFuture<SendResult<String, String>> acknowledgement;

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final TransactionTemplate transactionTemplate = new TransactionTemplate() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(new SimpleTransactionStatus());
        }
    };
    private final UUID eventId = UUID.randomUUID();
    private final UUID operationId = UUID.randomUUID();
    private final UUID senderOwnerId = UUID.randomUUID();
    private final UUID recipientOwnerId = UUID.randomUUID();
    private OutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new OutboxPublisher(kafkaTemplate, outboxRepository, mapper, transactionTemplate);
    }

    @Test
    void sendsResultContractAndMarksPublishedAfterKafkaAcknowledges() throws Exception {
        var event = OutboxEntity.builder()
                .eventId(eventId)
                .operationId(operationId)
                .status(PaymentResultStatus.SUCCESS)
                .operationType(OperationType.TRANSFER)
                .senderOwnerId(senderOwnerId)
                .recipientOwnerId(recipientOwnerId)
                .amount(BigDecimal.TEN)
                .currency(Currency.USD)
                .build();
        when(outboxRepository.findToPublish()).thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("payment-results"), eq(operationId.toString()), anyString()))
                .thenReturn(acknowledgement);
        when(outboxRepository.markPublishedAt(eventId, event.getLockedUntil())).thenReturn(1);

        publisher.publish();

        var payload = ArgumentCaptor.forClass(String.class);
        var calls = inOrder(kafkaTemplate, acknowledgement, outboxRepository);
        calls.verify(kafkaTemplate).send(eq("payment-results"), eq(operationId.toString()), payload.capture());
        calls.verify(acknowledgement).get(2, TimeUnit.SECONDS);
        calls.verify(outboxRepository).markPublishedAt(eventId, event.getLockedUntil());
        assertThat(mapper.readTree(payload.getValue())).isEqualTo(mapper.readTree("""
                {"eventId":"%s","operationId":"%s","status":"SUCCESS",
                 "operationType":"TRANSFER","senderOwnerId":"%s","recipientOwnerId":"%s","amount":10,"currency":"USD"}
                """.formatted(eventId, operationId, senderOwnerId, recipientOwnerId)));
    }

    @Test
    void leavesEventUnpublishedWhenKafkaRejectsSend() {
        var event = OutboxEntity.builder()
                .eventId(eventId)
                .operationId(operationId)
                .status(PaymentResultStatus.FAILED)
                .operationType(OperationType.WITHDRAW)
                .senderOwnerId(senderOwnerId)
                .amount(BigDecimal.TEN)
                .currency(Currency.EUR)
                .errorCode("CURRENCY_MISMATCH")
                .build();
        when(outboxRepository.findToPublish()).thenReturn(List.of(event));
        when(kafkaTemplate.send(eq("payment-results"), eq(operationId.toString()), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka unavailable")));

        publisher.publish();

        var payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("payment-results"), eq(operationId.toString()), payload.capture());
        assertThat(mapper.readTree(payload.getValue())).isEqualTo(mapper.readTree("""
                {"eventId":"%s","operationId":"%s","status":"FAILED","errorCode":"CURRENCY_MISMATCH",
                 "operationType":"WITHDRAW","senderOwnerId":"%s","amount":10,"currency":"EUR"}
                """.formatted(eventId, operationId, senderOwnerId)));
        verify(outboxRepository, never()).markPublishedAt(eventId, event.getLockedUntil());
    }
}
