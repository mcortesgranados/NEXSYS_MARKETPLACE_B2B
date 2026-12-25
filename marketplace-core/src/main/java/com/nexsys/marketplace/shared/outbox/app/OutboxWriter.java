package com.nexsys.marketplace.shared.outbox.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxRepository;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Unico punto de escritura de eventos de dominio (WF-03/WF-30).
 *
 * <p>Inserta la fila en {@code outbox_event} dentro de la transaccion del caso de uso: si la
 * transaccion hace rollback, el evento desaparece con el cambio. <b>No publica en Kafka</b> ni conoce
 * al broker: eso es del relay (WF-30). Devuelve el {@code eventId} para trazabilidad.</p>
 *
 * <p>Cada evento lleva la version incremental del agregado ({@code aggregateVersion} 1, 2, 3...), el
 * {@code correlationId} del MDC de la solicitud en curso ({@value #CORRELATION_MDC_KEY}) y el
 * {@code causationId} opcional: el {@code eventId} del evento que causo el comando, nulo cuando la
 * peticion es la raiz de la cadena (05 §3.3, ADR-10).</p>
 */
@Service
public class OutboxWriter {

    /**
     * Misma clave de MDC que {@code shared.api.CorrelationId.MDC_KEY}. Se repite aqui porque la capa
     * {@code app} no puede depender de {@code api} (regla PKG-01, {@code LayerArchitectureTest}).
     */
    static final String CORRELATION_MDC_KEY = "correlationId";

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    /** Escribe el evento con el {@code correlationId} de la solicitud en curso y sin causa previa. */
    @Transactional(propagation = Propagation.REQUIRED)
    public UUID append(UUID tenantId, String aggregateType, UUID aggregateId, String eventType,
                       int eventVersion, Object payload) {
        return append(tenantId, aggregateType, aggregateId, eventType, eventVersion, payload,
                currentCorrelationId(), null);
    }

    /**
     * Escribe el evento con correlacion y causa explicitas (consumidores que reaccionan a otro evento
     * pasan el {@code eventId} del mensaje recibido como {@code causationId}).
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public UUID append(UUID tenantId, String aggregateType, UUID aggregateId, String eventType,
                       int eventVersion, Object payload, String correlationId, UUID causationId) {
        UUID eventId = UUID.randomUUID();
        String json = serialize(payload);
        int aggregateVersion = outboxRepository.nextAggregateVersion(tenantId, aggregateId);
        outboxRepository.save(OutboxEvent.pending(
                eventId, tenantId, aggregateType, aggregateId, aggregateVersion, correlationId, causationId,
                eventType, eventVersion, json, Instant.now()));
        return eventId;
    }

    private static String currentCorrelationId() {
        String value = MDC.get(CORRELATION_MDC_KEY);
        return value == null || value.isBlank() ? UUID.randomUUID().toString() : value;
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("El payload del evento no es serializable a JSON", exception);
        }
    }
}
