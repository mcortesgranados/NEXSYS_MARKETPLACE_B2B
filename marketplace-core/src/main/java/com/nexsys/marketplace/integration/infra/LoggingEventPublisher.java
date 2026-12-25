package com.nexsys.marketplace.integration.infra;

import com.nexsys.marketplace.integration.domain.EventPublisher;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.events.TopicResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Publicador por defecto cuando no hay broker configurado (WF-30): deja en el log el topico, la clave
 * y el {@code eventId} para que la demo y las pruebas locales puedan seguir el recorrido del evento.
 * No es una publicacion real: para Kafka se selecciona {@code nexsys.outbox.publisher=kafka}.
 */
public class LoggingEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventPublisher.class);

    @Override
    public void publish(EventEnvelope envelope) {
        log.info("outbox-published topic={} key={} eventId={} eventType={} eventVersion={}",
                TopicResolver.topicFor(envelope),
                envelope.partitionKey(),
                envelope.eventId(),
                envelope.eventType(),
                envelope.eventVersion());
    }
}
