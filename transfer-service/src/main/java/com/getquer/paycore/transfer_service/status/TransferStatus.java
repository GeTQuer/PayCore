package com.getquer.paycore.transfer_service.status;

import com.getquer.paycore.contracts.PaymentResultStatus;

public enum TransferStatus {
    CREATED,
    IN_PROGRESS,
    RETRY_PENDING,
    SUCCESS,
    FAILED;

    public static TransferStatus from(PaymentResultStatus status) {
        return switch (status) {
            case SUCCESS -> SUCCESS;
            case FAILED -> FAILED;
        };
    }
}
