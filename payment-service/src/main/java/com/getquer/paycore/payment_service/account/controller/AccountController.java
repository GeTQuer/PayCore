package com.getquer.paycore.payment_service.account.controller;

import com.getquer.paycore.payment_service.account.dto.AccountResponse;
import com.getquer.paycore.payment_service.account.dto.CreateAccountRequest;
import com.getquer.paycore.payment_service.account.dto.UpdateAccountStatusRequest;
import com.getquer.paycore.payment_service.account.enums.AccountUpdateResult;
import com.getquer.paycore.payment_service.account.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Accounts", description = "Создание счетов, проверка баланса и управление статусом")
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @Operation(summary = "Создать счёт",
            description = "Новый счёт имеет статус ACTIVE и нулевой баланс. Скопируйте uuid из ответа для финансовых операций.")
    @ApiResponse(responseCode = "201", description = "Счёт создан", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse account = accountService.createAccount(request);
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.uuid())).body(account);
    }

    @Operation(summary = "Получить счёт и баланс",
            description = "Передайте uuid счёта, полученный при создании.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @GetMapping("/{accountId}")
    public AccountResponse findAccount(@PathVariable UUID accountId) {
        return accountService.findAccountByUUID(accountId);
    }

    @Operation(summary = "Найти счета владельца",
            description = "Передайте ownerId. Если у владельца нет счетов, возвращается пустой массив.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @GetMapping
    public List<AccountResponse> findByOwner(@RequestParam UUID ownerId) {
        return accountService.findAccountsByOwnerId(ownerId);
    }

    @Operation(summary = "Изменить статус счёта",
            description = "ACTIVE разрешает операции, BLOCKED запрещает. UPDATED означает изменение, UNCHANGED — статус уже совпадал.")
    @ApiResponse(responseCode = "200", description = "Запрос выполнен", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректный запрос", content = @Content)
    @ApiResponse(responseCode = "404", description = "Ресурс не найден", content = @Content)
    @PatchMapping("/{accountId}/status")
    public Map<String, AccountUpdateResult> updateStatus(
            @PathVariable UUID accountId,
            @Valid @RequestBody UpdateAccountStatusRequest request
    ) {
        return Map.of("result", accountService.updateStatus(accountId, request.status()));
    }
}
