package com.nexsys.marketplace.integration.app;

import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de un evento del outbox (WF-30). No expone el payload completo. */
public record OutboxEventResponse(
        UUID id,
        UUID tenantId,
        String aggregateType,
        UUID aggregateId,
        int aggregateVersion,
        String eventType,
        int eventVersion,
        String correlationId,
        UUID causationId,
        OutboxStatus status,
        int retryCount,
        Instant occurredAt,
        Instant createdAt,
        Instant publishedAt,
        Instant nextAttemptAt,
        Instant lockedUntil,
        String lastError) {

    public static OutboxEventResponse from(OutboxEvent event) {
        return new OutboxEventResponse(
                event.getId(),
                event.getTenantId(),
                event.getAggregateType(),
                event.getAggregateId(),
                event.getAggregateVersion(),
                event.getEventType(),
                event.getEventVersion(),
                event.getCorrelationId(),
                event.getCausationId(),
                event.getStatus(),
                event.getRetryCount(),
                event.getOccurredAt(),
                event.getCreatedAt(),
                event.getPublishedAt(),
                event.getNextAttemptAt(),
                event.getLockedUntil(),
                event.getLastError());
    }
}
