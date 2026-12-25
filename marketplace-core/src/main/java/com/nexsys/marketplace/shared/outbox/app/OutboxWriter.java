package com.nexsys.marketplace.shared.outbox.app;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.outbox.domain.OutboxEvent;
import com.nexsys.marketplace.shared.outbox.domain.OutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Unico punto de escritura de eventos de dominio (WF-03).
 *
 * <p>Inserta la fila en {@code outbox_event} dentro de la transaccion del caso de uso: si la
 * transaccion hace rollback, el evento desaparece con el cambio. <b>No publica en Kafka</b> ni conoce
 * al broker: eso es del relay (WF-30). Devuelve el {@code eventId} para trazabilidad.</p>
 */
@Service
public class OutboxWriter {

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public OutboxWriter(OutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public UUID append(UUID tenantId, String aggregateType, UUID aggregateId, String eventType,
                       int eventVersion, Object payload) {
        UUID eventId = UUID.randomUUID();
        String json = serialize(payload);
        outboxRepository.save(OutboxEvent.pending(
                eventId, tenantId, aggregateType, aggregateId, eventType, eventVersion, json, Instant.now()));
        return eventId;
    }

    private String serialize(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("El payload del evento no es serializable a JSON", exception);
        }
    }
}
