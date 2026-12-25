package com.nexsys.marketplace.shared.outbox.domain;

/** Ciclo de vida de un evento en el outbox transaccional. */
public enum OutboxStatus {
    PENDING,
    PUBLISHING,
    PUBLISHED,
    FAILED
}
