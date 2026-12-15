package com.getquer.paycore.transfer_service.service;

import com.getquer.paycore.transfer_service.enums.Currency;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.dto.response.TransferResponse;
import com.getquer.paycore.transfer_service.entity.Transfer;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.exception.IdempotencyConflictException;
import com.getquer.paycore.transfer_service.exception.InvalidAmountException;
import com.getquer.paycore.transfer_service.exception.TransferNotFoundException;
import com.getquer.paycore.transfer_service.outbox.OutboxService;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private TransferService transferService;

    @Test
    void reportsMissingTransferAfterConflictOrInsert() {
        UUID key = UUID.randomUUID();
        var command = new TransferCommand(UUID.randomUUID(), OperationType.DEPOSIT, null,
                UUID.randomUUID(), BigDecimal.TEN, Currency.RUB);
        when(transferRepository.insertIfAbsent(command, key)).thenReturn(0, 1);

        var conflict = assertThrows(IllegalStateException.class, () -> transferService.execute(command, key));
        assertTrue(conflict.getMessage().contains(key.toString()));
        var missing = assertThrows(IllegalStateException.class, () -> transferService.execute(command, key));
        assertTrue(missing.getMessage().contains(command.operationId().toString()));
        verifyNoInteractions(outboxService);
    }

    @Test
    void executeThrowsInvalidAmountWhenAmountIsNullOrNonPositive() {
        UUID opId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();

        assertThrows(InvalidAmountException.class, () ->
                transferService.execute(new TransferCommand(opId, OperationType.TRANSFER, sender, recipient, null, Currency.RUB), UUID.randomUUID()));
        assertThrows(InvalidAmountException.class, () ->
                transferService.execute(new TransferCommand(opId, OperationType.TRANSFER, sender, recipient, BigDecimal.ZERO, Currency.RUB), UUID.randomUUID()));
        assertThrows(InvalidAmountException.class, () ->
                transferService.execute(new TransferCommand(opId, OperationType.TRANSFER, sender, recipient, new BigDecimal("-1.00"), Currency.RUB), UUID.randomUUID()));

        verifyNoInteractions(transferRepository, outboxService);
    }

    @Test
    void executeCreatesNewTransferAndRegistersOutboxEvent() {
        UUID opId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("150.50");
        UUID key = UUID.randomUUID();
        TransferCommand command = new TransferCommand(opId, OperationType.TRANSFER, sender, recipient, amount, Currency.RUB);

        Transfer saved = Transfer.builder()
                .operationId(opId)
                .operationType(OperationType.TRANSFER)
                .senderUuid(sender)
                .recipientUuid(recipient)
                .amount(amount)
                .currency(Currency.RUB)
                .status(TransferStatus.CREATED)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        when(transferRepository.findById(opId))
                .thenReturn(Optional.of(saved));
        when(transferRepository.insertIfAbsent(command, key)).thenReturn(1);

        TransferResponse response = transferService.execute(command, key);

        assertEquals(opId, response.operationId());
        assertEquals(OperationType.TRANSFER, response.operationType());
        assertEquals(TransferStatus.CREATED, response.status());
        assertEquals(0, amount.compareTo(response.amount()));
        verify(outboxService).register(command);
    }

    @Test
    void executeReturnsExistingTransferOnIdempotentRetryWithDifferentScaleAmount() {
        UUID opId = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        TransferCommand command = new TransferCommand(opId, OperationType.DEPOSIT, null, recipient, new BigDecimal("100.0"), Currency.RUB);

        Transfer existing = Transfer.builder()
                .operationId(opId)
                .operationType(OperationType.DEPOSIT)
                .senderUuid(null)
                .recipientUuid(recipient)
                .amount(new BigDecimal("100.00"))
                .currency(Currency.RUB)
                .status(TransferStatus.IN_PROGRESS)
                .build();

        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        TransferResponse response = transferService.execute(command, key);

        assertEquals(opId, response.operationId());
        assertEquals(TransferStatus.IN_PROGRESS, response.status());
        verify(transferRepository).insertIfAbsent(command, key);
        verifyNoInteractions(outboxService);
    }

    @Test
    void executeThrowsIdempotencyConflictWhenParametersDiffer() {
        UUID opId = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        TransferCommand command = new TransferCommand(opId, OperationType.DEPOSIT, null, recipient, new BigDecimal("200.00"), Currency.RUB);

        Transfer existing = Transfer.builder()
                .operationId(opId)
                .operationType(OperationType.DEPOSIT)
                .senderUuid(null)
                .recipientUuid(recipient)
                .amount(new BigDecimal("100.00"))
                .currency(Currency.RUB)
                .status(TransferStatus.CREATED)
                .build();

        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        assertThrows(IdempotencyConflictException.class, () -> transferService.execute(command, key));
        verifyNoInteractions(outboxService);
    }

    @Test
    void rejectsChangedCurrencyForSameKey() {
        UUID key = UUID.randomUUID();
        UUID recipient = UUID.randomUUID();
        TransferCommand retry = new TransferCommand(UUID.randomUUID(), OperationType.DEPOSIT,
                null, recipient, BigDecimal.TEN, Currency.USD);
        Transfer existing = Transfer.builder().operationId(UUID.randomUUID()).operationType(OperationType.DEPOSIT)
                .recipientUuid(recipient).amount(BigDecimal.TEN).currency(Currency.RUB).build();
        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));

        assertThrows(IdempotencyConflictException.class, () -> transferService.execute(retry, key));
        verifyNoInteractions(outboxService);
    }

    @Test
    void executeHandlesRaceConditionWhenInsertIfAbsentReturnsZero() {
        UUID opId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        TransferCommand command = new TransferCommand(UUID.randomUUID(), OperationType.WITHDRAW, sender, null, new BigDecimal("50.00"), Currency.RUB);

        Transfer existing = Transfer.builder()
                .operationId(opId)
                .operationType(OperationType.WITHDRAW)
                .senderUuid(sender)
                .recipientUuid(null)
                .amount(new BigDecimal("50.00"))
                .currency(Currency.RUB)
                .status(TransferStatus.CREATED)
                .build();

        UUID key = UUID.randomUUID();
        when(transferRepository.findByIdempotencyKey(key)).thenReturn(Optional.of(existing));
        when(transferRepository.insertIfAbsent(command, key)).thenReturn(0);

        TransferResponse response = transferService.execute(command, key);

        assertEquals(opId, response.operationId());
        verifyNoInteractions(outboxService);
    }

    @Test
    void getStatusThrowsNotFoundWhenMissing() {
        UUID opId = UUID.randomUUID();
        when(transferRepository.findById(opId)).thenReturn(Optional.empty());

        assertThrows(TransferNotFoundException.class, () -> transferService.getStatus(opId));
    }
}
