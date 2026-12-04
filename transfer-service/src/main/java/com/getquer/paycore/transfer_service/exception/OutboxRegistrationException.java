package com.getquer.paycore.transfer_service.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class OutboxRegistrationException extends RuntimeException {

    public OutboxRegistrationException(String message) {
        super(message);
    }

    public OutboxRegistrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
