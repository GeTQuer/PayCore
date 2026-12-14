package com.getquer.paycore.transfer_service.outbox;

import com.getquer.paycore.transfer_service.enums.Currency;
import com.getquer.paycore.transfer_service.dto.PaymentCommandMessage;
import com.getquer.paycore.transfer_service.entity.OutboxEvent;
import org.springframework.context.ApplicationEventPublisher;
import java.util.Optional;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.exception.OutboxRegistrationException;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxServiceTest {

    @Mock
    private OutboxEventRepository outboxRepository;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private OutboxService outboxService;

    @Mock
    private ApplicationEventPublisher publisher;

    @Test
    void ignoresBothOutcomesWhenAnotherWorkerReclaimedTheEvent() {
        var event = OutboxEvent.builder().eventId(UUID.randomUUID()).build();
        event.claimForPublication();
        when(outboxRepository.findClaimForUpdate(event.getEventId(), event.getNextRetryAt()))
                .thenReturn(Optional.empty());

        outboxService.markPublished(event);
        outboxService.markPending(event, "timeout");

        verify(outboxRepository, org.mockito.Mockito.times(2))
                .findClaimForUpdate(event.getEventId(), event.getNextRetryAt());
        org.mockito.Mockito.verifyNoInteractions(publisher);
    }

    @Test
    void registerSerializesMessageAndCallsRepository() {
        UUID opId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        TransferCommand command = new TransferCommand(opId, OperationType.TRANSFER, sender, recipient, new BigDecimal("75.00"), Currency.RUB);

        when(objectMapper.writeValueAsString(any(PaymentCommandMessage.class))).thenReturn("{\"operationId\":\"" + opId + "\"}");
        when(outboxRepository.registerEvent(any(PaymentCommandMessage.class), eq("payment-commands"), any(String.class)))
                .thenReturn(1);

        outboxService.register(command);

        ArgumentCaptor<PaymentCommandMessage> msgCaptor = ArgumentCaptor.forClass(PaymentCommandMessage.class);
        verify(outboxRepository).registerEvent(msgCaptor.capture(), eq("payment-commands"), eq("{\"operationId\":\"" + opId + "\"}"));
        PaymentCommandMessage captured = msgCaptor.getValue();
        assertNotNull(captured.eventId());
        assertNotNull(captured.createdAt());
        assertEquals(opId, captured.operationId());
        assertEquals(OperationType.TRANSFER, captured.operationType());
    }

    @Test
    void registerThrowsOutboxRegistrationExceptionWhenAlreadyRegistered() {
        TransferCommand command = new TransferCommand(
                UUID.randomUUID(), OperationType.DEPOSIT, null, UUID.randomUUID(), new BigDecimal("10.00"), Currency.RUB);
        when(objectMapper.writeValueAsString(any(PaymentCommandMessage.class))).thenReturn("{}");
        when(outboxRepository.registerEvent(any(PaymentCommandMessage.class), eq("payment-commands"), eq("{}")))
                .thenReturn(0);

        assertThrows(OutboxRegistrationException.class, () -> outboxService.register(command));
    }

    @Test
    void registerThrowsOutboxRegistrationExceptionOnSerializationFailure() {
        TransferCommand command = new TransferCommand(
                UUID.randomUUID(), OperationType.DEPOSIT, null, UUID.randomUUID(), new BigDecimal("10.00"), Currency.RUB);
        when(objectMapper.writeValueAsString(any())).thenThrow(new RuntimeException("boom"));

        assertThrows(OutboxRegistrationException.class, () -> outboxService.register(command));
    }
}
