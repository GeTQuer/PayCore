package com.getquer.paycore.payment_service.operation.controller;

import com.getquer.paycore.payment_service.PaymentCommand;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.dto.DepositRequest;
import com.getquer.paycore.payment_service.operation.dto.PaymentOperationResponse;
import com.getquer.paycore.payment_service.operation.dto.TransferRequest;
import com.getquer.paycore.payment_service.operation.dto.WithdrawRequest;
import com.getquer.paycore.payment_service.operation.enums.OperationType;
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
@RequestMapping("/api/v1/operations")
@RequiredArgsConstructor
public class PaymentOperationController {

    private final AccountService accountService;

    @PostMapping("/deposit")
    public PaymentOperationResponse deposit(@Valid @RequestBody DepositRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.DEPOSIT, null, request.recipientUuid(), request.amount())));
    }

    @PostMapping("/withdraw")
    public PaymentOperationResponse withdraw(@Valid @RequestBody WithdrawRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.WITHDRAW, request.senderUuid(), null, request.amount())));
    }

    @PostMapping("/transfer")
    public PaymentOperationResponse transfer(@Valid @RequestBody TransferRequest request) {
        return PaymentOperationResponse.from(accountService.execute(new PaymentCommand(
                request.operationId(), OperationType.TRANSFER, request.senderUuid(), request.recipientUuid(), request.amount())));
    }

    @GetMapping("/{operationId}")
    public PaymentOperationResponse findOperation(@PathVariable UUID operationId) {
        return PaymentOperationResponse.from(accountService.findOperationById(operationId));
    }
}
