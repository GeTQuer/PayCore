package com.getquer.paycore.payment_service.common.exception;

import com.getquer.paycore.payment_service.account.exceptions.AccountNotActiveException;
import com.getquer.paycore.payment_service.account.exceptions.AccountNotFoundException;
import com.getquer.paycore.payment_service.account.exceptions.BalanceLimitExceededException;
import com.getquer.paycore.payment_service.account.exceptions.BalanceUpdateRejectedException;
import com.getquer.paycore.payment_service.account.exceptions.CurrencyMismatchException;
import com.getquer.paycore.payment_service.account.exceptions.InsufficientFundsException;
import com.getquer.paycore.payment_service.account.exceptions.InvalidAmountException;
import com.getquer.paycore.payment_service.account.exceptions.SelfTransferException;
import com.getquer.paycore.payment_service.account.exceptions.TransferFailedException;
import com.getquer.paycore.payment_service.operation.exceptions.IdempotencyConflictException;
import com.getquer.paycore.payment_service.operation.exceptions.InvalidPaymentCommandException;
import com.getquer.paycore.payment_service.operation.exceptions.OperationNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Map;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler({
            AccountNotActiveException.class, AccountNotFoundException.class, BalanceUpdateRejectedException.class,
            CurrencyMismatchException.class, InsufficientFundsException.class, InvalidAmountException.class,
            SelfTransferException.class, TransferFailedException.class, IdempotencyConflictException.class,
            InvalidPaymentCommandException.class, OperationNotFoundException.class
    })
    public ResponseEntity<ProblemDetail> handleDomainError(RuntimeException exception) {
        ProblemDetail problem = switch (exception) {
            case AccountNotFoundException error -> problem(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", error.getMessage());
            case OperationNotFoundException error -> problem(HttpStatus.NOT_FOUND, "OPERATION_NOT_FOUND", error.getMessage());
            case InvalidPaymentCommandException error -> problem(HttpStatus.BAD_REQUEST, "INVALID_COMMAND", error.getMessage());
            case InvalidAmountException error -> problem(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT", error.getMessage());
            case SelfTransferException error -> problem(HttpStatus.BAD_REQUEST, "SELF_TRANSFER", error.getMessage());
            case CurrencyMismatchException error -> problem(HttpStatus.UNPROCESSABLE_CONTENT, "CURRENCY_MISMATCH", error.getMessage());
            case InsufficientFundsException error -> problem(HttpStatus.CONFLICT, "INSUFFICIENT_FUNDS", error.getMessage());
            case AccountNotActiveException error -> problem(HttpStatus.CONFLICT, "ACCOUNT_NOT_ACTIVE", error.getMessage());
            case IdempotencyConflictException error -> problem(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", error.getMessage());
            case BalanceLimitExceededException error -> problem(HttpStatus.CONFLICT, "BALANCE_LIMIT_EXCEEDED", error.getMessage());
            case BalanceUpdateRejectedException error -> problem(HttpStatus.CONFLICT, "BALANCE_UPDATE_REJECTED", error.getMessage());
            case TransferFailedException error -> problem(HttpStatus.CONFLICT, "TRANSFER_FAILED", error.getMessage());
            default -> throw new IllegalArgumentException("Unsupported domain exception", exception);
        };
        return ResponseEntity.of(problem).build();
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpectedError(Exception exception) {
        log.error("Unexpected request failure", exception);
        return ResponseEntity.of(problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "The request could not be completed")).build();
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        ProblemDetail problem = problem(status, "VALIDATION_FAILED", "Request validation failed");
        List<Map<String, String>> violations = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message", validationMessage(error)))
                .toList();
        problem.setProperty("violations", violations);
        return super.handleExceptionInternal(exception, problem, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        ProblemDetail response;
        if (status.is5xxServerError()) {
            log.error("Request handling failed", exception);
            response = problem(status, "INTERNAL_ERROR", "The request could not be completed");
        } else if (exception instanceof HttpMessageNotReadableException) {
            response = problem(status, "INVALID_REQUEST_BODY", "Request body is missing or has an invalid format");
        } else {
            response = problem(status, "INVALID_REQUEST", "The request could not be processed");
        }
        return super.handleExceptionInternal(exception, response, headers, status, request);
    }

    private static String validationMessage(DefaultMessageSourceResolvable error) {
        return error.getDefaultMessage() == null ? "Invalid value" : error.getDefaultMessage();
    }

    private static ProblemDetail problem(HttpStatusCode status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
