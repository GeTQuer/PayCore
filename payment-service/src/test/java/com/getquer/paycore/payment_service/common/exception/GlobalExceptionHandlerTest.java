package com.getquer.paycore.payment_service.common.exception;

import com.getquer.paycore.payment_service.account.controller.AccountController;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.BalanceUpdateRejectedException;
import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;
import com.getquer.paycore.payment_service.account.exceptions.InvalidAmountException;
import com.getquer.paycore.payment_service.account.exceptions.SelfTransferException;
import com.getquer.paycore.payment_service.account.exceptions.TransferFailedException;
import com.getquer.paycore.payment_service.account.service.AccountService;
import com.getquer.paycore.payment_service.operation.controller.PaymentOperationController;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import com.getquer.paycore.payment_service.operation.exceptions.OperationNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private static final UUID ID = UUID.fromString("32d5ab8a-b111-42dc-a919-2ed328236067");

    private final AccountService service = mock(AccountService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AccountController(service),
                    new PaymentOperationController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @ParameterizedTest
    @MethodSource("domainErrors")
    void mapsDomainFailures(RuntimeException error, int httpStatus, String code) throws Exception {
        when(service.findAccountByUUID(ID)).thenThrow(error);

        mvc.perform(get("/api/v1/accounts/{accountId}", ID))
                .andExpect(status().is(httpStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(httpStatus))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").value(error.getMessage()));
    }

    static Stream<Arguments> domainErrors() {
        return Stream.of(
                Arguments.of(new AccountNotFoundException(ID), 404, "ACCOUNT_NOT_FOUND"),
                Arguments.of(new OperationNotFoundException(ID), 404, "OPERATION_NOT_FOUND"),
                Arguments.of(new InvalidPaymentCommandException("Invalid command"), 400, "INVALID_COMMAND"),
                Arguments.of(new InvalidAmountException(), 400, "INVALID_AMOUNT"),
                Arguments.of(new SelfTransferException(), 400, "SELF_TRANSFER"),
                Arguments.of(new CurrencyMismatchException(), 422, "CURRENCY_MISMATCH"),
                Arguments.of(new InsufficientFundsException(ID), 409, "INSUFFICIENT_FUNDS"),
                Arguments.of(new AccountNotActiveException(ID), 409, "ACCOUNT_NOT_ACTIVE"),
                Arguments.of(new BalanceUpdateRejectedException(ID), 409, "BALANCE_UPDATE_REJECTED"),
                Arguments.of(new TransferFailedException(), 409, "TRANSFER_FAILED"),
                Arguments.of(new IdempotencyConflictException(ID), 409, "IDEMPOTENCY_CONFLICT")
        );
    }

    @Test
    void validatesAccountCreationAndStatusFields() throws Exception {
        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[*].field", hasItems("ownerId", "currency")));
        mvc.perform(patch("/api/v1/accounts/{accountId}/status", ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[*].field", hasItems("status")));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @MethodSource("invalidOperations")
    void validatesRequiredPaymentFields(String operation, String... fields) throws Exception {
        mvc.perform(post("/api/v1/operations/{operation}", operation)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"amount": 0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[*].field", hasItems(fields)));
        verifyNoInteractions(service);
    }

    static Stream<Arguments> invalidOperations() {
        return Stream.of(
                Arguments.of("deposit", new String[]{"operationId", "recipientUuid", "amount"}),
                Arguments.of("withdraw", new String[]{"operationId", "senderUuid", "amount"}),
                Arguments.of("transfer", new String[]{"operationId", "senderUuid", "recipientUuid", "amount"})
        );
    }

    @Test
    void handlesMalformedBodyAndInvalidParameters() throws Exception {
        mvc.perform(post("/api/v1/accounts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ownerId": "%s", "currency": "GBP"}
                                """.formatted(ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"));
        mvc.perform(get("/api/v1/accounts/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(service);
    }

    @Test
    void hidesDatabaseDetailsFromClients() throws Exception {
        when(service.findAccountByUUID(ID)).thenThrow(new DataAccessResourceFailureException("SELECT private_field"));

        mvc.perform(get("/api/v1/accounts/{accountId}", ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("private_field"))));
    }
}
