package com.nexsys.marketplace.shared.idempotency.domain;

/** Estado del registro de idempotencia de una operacion. */
public enum IdempotencyStatus {
    IN_PROGRESS,
    COMPLETED
}
