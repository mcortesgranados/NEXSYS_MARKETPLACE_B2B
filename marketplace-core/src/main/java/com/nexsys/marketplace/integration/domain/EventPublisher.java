package com.nexsys.marketplace.integration.domain;

import com.nexsys.marketplace.shared.events.EventEnvelope;

/**
 * Puerto de publicacion de eventos del outbox (WF-30). El adaptador real publica en Kafka con clave
 * {@code tenantId:aggregateId}; en pruebas se sustituye por un grabador en memoria.
 *
 * <p>La implementacion debe confirmar la entrega al broker antes de volver (acks=all); si lanza, el
 * relay registra el intento fallido y reprograma el evento con backoff.</p>
 */
public interface EventPublisher {

    void publish(EventEnvelope envelope);
}
