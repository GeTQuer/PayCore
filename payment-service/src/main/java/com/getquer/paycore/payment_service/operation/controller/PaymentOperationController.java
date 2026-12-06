package com.getquer.paycore.payment_service.operation.controller;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.dto.DepositRequest;
import com.getquer.paycore.payment_service.operation.dto.PaymentOperationResponse;
import com.getquer.paycore.payment_service.operation.dto.TransferRequest;
import com.getquer.paycore.payment_service.operation.dto.WithdrawRequest;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Payment Operations", description = "Прямые операции и просмотр истории, включая команды из Kafka")
@RequestMapping("/api/v1/operations")
@RequiredArgsConstructor
public class PaymentOperationController {

    private final AccountService accountService;

    @Operation(summary = "Пополнить счёт напрямую",
            description = "Используйте UUID счёта в recipientUuid. Для повтора с теми же данными используйте исходный operationId.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @PostMapping("/deposit")
    public PaymentOperationResponse deposit(@Valid @RequestBody DepositRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.DEPOSIT, null, request.recipientUuid(), request.amount())));
    }

    @Operation(summary = "Списать средства напрямую",
            description = "Используйте UUID счёта в senderUuid. Для нового списания используйте новый operationId.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @PostMapping("/withdraw")
    public PaymentOperationResponse withdraw(@Valid @RequestBody WithdrawRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.WITHDRAW, request.senderUuid(), null, request.amount())));
    }

    @Operation(summary = "Перевести средства напрямую",
            description = "Используйте UUID двух разных активных счетов одной валюты. Для проверки через Kafka отправьте команду через Transfer Service.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @ApiResponse(responseCode = "409", description = "Операция отклонена или operationId уже использован с другими данными", content = @Content)
    @ApiResponse(responseCode = "422", description = "Валюты счетов различаются", content = @Content)
    @PostMapping("/transfer")
    public PaymentOperationResponse transfer(@Valid @RequestBody TransferRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.TRANSFER, request.senderUuid(), request.recipientUuid(), request.amount())));
    }

    @Operation(summary = "Получить выполненную операцию",
            description = "Для команды из Transfer Service укажите тот же operationId. Пока результат не сохранён, ответ может быть 404.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @GetMapping("/{operationId}")
    public PaymentOperationResponse findOperation(@PathVariable UUID operationId) {
        return PaymentOperationResponse.from(accountService.findOperationById(operationId));
    }
}
