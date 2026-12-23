package com.getquer.paycore.transfer_service.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class SelfTransferException extends RuntimeException {
    public SelfTransferException() {
        super("Счета отправителя и получателя должны различаться");
    }
}
