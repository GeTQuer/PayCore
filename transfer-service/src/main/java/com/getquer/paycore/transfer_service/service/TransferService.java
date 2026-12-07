package com.getquer.paycore.transfer_service.service;

import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.dto.response.TransferResponse;
import com.getquer.paycore.transfer_service.entity.Transfer;
import com.getquer.paycore.transfer_service.exception.ConcurrentOperationException;
import com.getquer.paycore.transfer_service.exception.IdempotencyConflictException;
import com.getquer.paycore.transfer_service.exception.InvalidAmountException;
import com.getquer.paycore.transfer_service.exception.OutboxRegistrationException;
import com.getquer.paycore.transfer_service.exception.TransferNotFoundException;
import com.getquer.paycore.transfer_service.outbox.OutboxService;
import com.getquer.paycore.transfer_service.repository.OutboxEventRepository;
import com.getquer.paycore.transfer_service.repository.TransferRepository;
import com.getquer.paycore.transfer_service.status.TransferStatus;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransferService {
    private final TransferRepository transferRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final OutboxService outboxService;

    @Transactional
    public TransferResponse execute(TransferCommand command){
        log.info("Начало обработки операции: operationId={}, type={}, amount={}",
                command.operationId(), command.operationType(), command.amount());

        if (command.amount() == null ||
                command.amount().compareTo(BigDecimal.ZERO) <= 0){
            log.warn("Некорректная сумма операции: operationId={}, amount={}",
                    command.operationId(), command.amount());
            throw new InvalidAmountException("Сумма операции должна быть больше нуля");
        }

        var transferEntity = transferRepository.findById(command.operationId());
        if (!transferEntity.isEmpty()){
            log.info("Операция operationId={} уже найдена, выполняем проверку идемпотентности",
                    command.operationId());
            Transfer existing = transferEntity.get();
            validateIdempotency(existing, command);
            return mapToDto(existing);
        }

        int inserted = transferRepository.insertIfAbsent(command);
        if (inserted == 0) {
            Transfer existing = transferRepository
                    .findById(command.operationId())
                    .orElseThrow();

            validateIdempotency(existing, command);

            return mapToDto(existing);
        }

        TransferResponse response = mapToDto(transferRepository.
                findById(command.operationId()).orElseThrow()
        );
        log.info("Операция operationId={} успешно зарегистрирована со статусом {}",
                response.operationId(), response.status());
        outboxService.register(command);

        return response;
    }

    public TransferResponse getStatus(UUID operationId) {
        return transferRepository.findById(operationId)
                .map(this::mapToDto)
                .orElseThrow(() -> new TransferNotFoundException(
                        "Операция с идентификатором " + operationId + " не найдена"
                ));
    }

    private void validateIdempotency(Transfer existing, TransferCommand command){
        boolean sameType = Objects.equals(existing.getOperationType(), command.operationType());
        boolean sameSender = Objects.equals(existing.getSenderUuid(), command.senderUuid());
        boolean sameRecipient = Objects.equals(existing.getRecipientUuid(), command.recipientUuid());
        boolean sameAmount = existing.getAmount() != null
                && command.amount() != null
                && existing.getAmount().compareTo(command.amount()) == 0;

        if (!sameType || !sameSender || !sameRecipient || !sameAmount) {
            log.warn("Конфликт идемпотентности для operationId={}: параметры запроса не совпадают с сохранёнными",
                    command.operationId());
            throw new IdempotencyConflictException(
                    "Операция с идентификатором " + command.operationId() + " уже существует с другими параметрами"
            );
        }
    }

    private TransferResponse mapToDto(Transfer transfer){
        return new TransferResponse(
                transfer.getOperationId(),
                transfer.getOperationType(),
                transfer.getSenderUuid(),
                transfer.getRecipientUuid(),
                transfer.getAmount(),
                transfer.getStatus(),
                transfer.getErrorMessage(),
                transfer.getCreatedAt(),
                transfer.getUpdatedAt()
        );
    }

}
