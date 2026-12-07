package com.getquer.paycore.transfer_service.status;

public enum PaymentResultStatus {
    SUCCESS,
    FAILED;

    public TransferStatus toTransferStatus() {
        return switch (this) {
            case SUCCESS -> TransferStatus.SUCCESS;
            case FAILED -> TransferStatus.FAILED;
        };
    }
}

