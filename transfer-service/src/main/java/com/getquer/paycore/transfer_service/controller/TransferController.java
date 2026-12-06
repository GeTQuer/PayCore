package com.getquer.paycore.transfer_service.controller;

import com.getquer.paycore.transfer_service.dto.request.DepositRequest;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.dto.request.TransferRequest;
import com.getquer.paycore.transfer_service.dto.request.WithdrawRequest;
import com.getquer.paycore.transfer_service.dto.response.TransferResponse;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Transfer Commands", description = "Асинхронные команды для проверки сценария через Kafka")
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    @Operation(summary = "Отправить команду пополнения",
            description = "Подставьте UUID созданного счёта в recipientUuid. HTTP 202 подтверждает приём команды.")
    @ApiResponse(responseCode = "202", description = "Команда принята или найдена ранее", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @PostMapping("/deposit")
    public ResponseEntity<TransferResponse> deposit(@Valid @RequestBody DepositRequest request) {
        TransferCommand command = new TransferCommand(
                request.operationId(),
                OperationType.DEPOSIT,
                null,
                request.recipientUuid(),
                request.amount()
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(transferService.execute(command));
    }

    @Operation(summary = "Отправить команду списания",
            description = "Подставьте UUID счёта списания в senderUuid. Для новой команды используйте новый operationId.")
    @ApiResponse(responseCode = "202", description = "Команда принята или найдена ранее", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @PostMapping("/withdraw")
    public ResponseEntity<TransferResponse> withdraw(@Valid @RequestBody WithdrawRequest request) {
        TransferCommand command = new TransferCommand(
                request.operationId(),
                OperationType.WITHDRAW,
                request.senderUuid(),
                null,
                request.amount()
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(transferService.execute(command));
    }

    @Operation(summary = "Отправить команду перевода",
            description = "Укажите operationType = TRANSFER и UUID двух разных счетов. Результат ищите в Payment Service по operationId.")
    @ApiResponse(responseCode = "202", description = "Команда принята или найдена ранее", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @PostMapping("/transfer")
    public ResponseEntity<TransferResponse> transfer(@Valid @RequestBody TransferRequest request) {
        TransferCommand command = new TransferCommand(
                request.operationId(),
                OperationType.TRANSFER,
                request.senderUuid(),
                request.recipientUuid(),
                request.amount()
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(transferService.execute(command));
    }

    @Operation(summary = "Проверить состояние команды",
            description = "IN_PROGRESS означает публикацию в Kafka. Исполнение подтверждается операцией и изменением баланса в Payment Service.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @GetMapping("/{operationId}")
    public ResponseEntity<TransferResponse> getStatus(@PathVariable UUID operationId) {
        return ResponseEntity.ok(transferService.getStatus(operationId));
    }
}
