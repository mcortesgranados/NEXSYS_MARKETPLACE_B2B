package com.nexsys.marketplace.shared.events;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Sobre de un evento de dominio publicado por el relay del outbox (WF-30, ADR-10, 05 §3.3).
 *
 * <p>Es el mensaje que viaja por el broker: identifica el evento con {@code eventId} (mismo id de la
 * fila de {@code outbox_event}), lleva el tenant (nulo solo en eventos de plataforma), el tipo y la
 * version del evento, la version del agregado ({@code aggregateVersion} 1, 2, 3...), el
 * {@code correlationId} de la peticion originadora, el {@code causationId} (el {@code eventId} del
 * evento que causo el comando; nulo en una peticion raiz), el instante en que ocurrio y el payload
 * JSON tal cual se persistio en el outbox. El consumidor deduplica por {@code (consumer, eventId)} en
 * {@code inbox_message} y, si proyecta estado, descarta un {@code aggregateVersion} menor o igual al
 * ultimo aplicado.</p>
 */
public record EventEnvelope(
        UUID eventId,
        UUID tenantId,
        String aggregateType,
        UUID aggregateId,
        int aggregateVersion,
        String eventType,
        int eventVersion,
        String correlationId,
        UUID causationId,
        String payload,
        Instant occurredAt) {

    public EventEnvelope {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(aggregateType, "aggregateType");
        Objects.requireNonNull(aggregateId, "aggregateId");
        if (aggregateVersion < 1) {
            throw new IllegalArgumentException("aggregateVersion debe ser >= 1");
        }
        Objects.requireNonNull(eventType, "eventType");
        if (eventVersion < 1) {
            throw new IllegalArgumentException("eventVersion debe ser >= 1");
        }
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /** Clave de particion de Kafka: {@code tenantId:aggregateId} (misma clave mantiene el orden por agregado). */
    public String partitionKey() {
        String tenant = tenantId == null ? "platform" : tenantId.toString();
        return tenant + ":" + aggregateId;
    }
}
