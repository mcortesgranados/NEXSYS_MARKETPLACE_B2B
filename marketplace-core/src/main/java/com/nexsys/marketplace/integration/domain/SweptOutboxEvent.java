package com.nexsys.marketplace.integration.domain;

import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;

import java.util.UUID;

/** Resultado del barrido de un evento PUBLISHING huerfano: id y estado en que quedo. */
public record SweptOutboxEvent(UUID eventId, OutboxStatus status) {
}
