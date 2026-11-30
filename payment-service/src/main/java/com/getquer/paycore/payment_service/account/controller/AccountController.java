package com.getquer.paycore.payment_service.account.controller;

import com.getquer.paycore.payment_service.account.dto.AccountResponse;
import com.getquer.paycore.payment_service.account.dto.CreateAccountRequest;
import com.getquer.paycore.payment_service.account.dto.UpdateAccountStatusRequest;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse account = accountService.createAccount(request);
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.uuid())).body(account);
    }

    @GetMapping("/{accountId}")
    public AccountResponse findAccount(@PathVariable UUID accountId) {
        return accountService.findAccountByUUID(accountId);
    }

    @GetMapping
    public List<AccountResponse> findByOwner(@RequestParam UUID ownerId) {
        return accountService.findAccountsByOwnerId(ownerId);
    }

    @PatchMapping("/{accountId}/status")
    public Map<String, AccountUpdateResult> updateStatus(
            @PathVariable UUID accountId,
            @Valid @RequestBody UpdateAccountStatusRequest request
    ) {
        return Map.of("result", accountService.updateStatus(accountId, request.status()));
    }
}
