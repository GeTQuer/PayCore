package com.getquer.paycore.transfer_service.status;

public enum OutboxStatus {
    PENDING,
    SENDING,
    SENT,
    FAILED
}