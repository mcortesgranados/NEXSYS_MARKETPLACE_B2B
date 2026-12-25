package com.nexsys.marketplace.shared.inbox.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Mensaje que un consumidor no pudo procesar y se deriva a la cola de mensajes muertos (DLQ).
 *
 * <p>WF-30 define el contrato y la evidencia en {@code inbox_message} ({@code status = FAILED} con
 * {@code error}); la tabla durable {@code dlq_record} y su API llegan con WF-40. {@code originalTopic}
 * permite publicar en {@code <topico>.dlq} y reproducir con el mismo {@code messageId}.</p>
 */
public record DeadLetter(
        String consumer,
        UUID messageId,
        UUID tenantId,
        String eventType,
        int eventVersion,
        String payload,
        String originalTopic,
        String error,
        Instant failedAt) {

    public DeadLetter {
        Objects.requireNonNull(consumer, "consumer");
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(originalTopic, "originalTopic");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(failedAt, "failedAt");
    }
}
