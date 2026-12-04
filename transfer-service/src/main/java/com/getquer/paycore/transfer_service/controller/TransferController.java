package com.getquer.paycore.transfer_service.controller;

import com.getquer.paycore.transfer_service.dto.request.DepositRequest;
import com.getquer.paycore.transfer_service.dto.request.TransferCommand;
import com.getquer.paycore.transfer_service.dto.request.TransferRequest;
import com.getquer.paycore.transfer_service.dto.request.WithdrawRequest;
import com.getquer.paycore.transfer_service.dto.response.TransferResponse;
import com.getquer.paycore.transfer_service.enums.OperationType;
import com.getquer.paycore.transfer_service.service.TransferService;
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
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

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

    @GetMapping("/{operationId}")
    public ResponseEntity<TransferResponse> getStatus(@PathVariable UUID operationId) {
        return ResponseEntity.ok(transferService.getStatus(operationId));
    }
}
