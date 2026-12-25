package com.nexsys.marketplace.integration.infra;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.integration.domain.EventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Selecciona el publicador de eventos del outbox (WF-30) segun {@code nexsys.outbox.publisher}:
 * {@code logging} (por defecto, sin broker), {@code kafka} (productor real con
 * {@code nexsys.outbox.kafka.bootstrap-servers}) o cualquier otro valor para el que una prueba inyecte
 * su propio bean {@link EventPublisher} (por ejemplo {@code recording}).
 */
@Configuration
public class OutboxMessagingConfiguration {

    @Bean
    @ConditionalOnProperty(name = "nexsys.outbox.publisher", havingValue = "kafka")
    public EventPublisher kafkaEventPublisher(
            @Value("${nexsys.outbox.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers,
            ObjectMapper objectMapper) {
        return new KafkaEventPublisher(bootstrapServers, objectMapper);
    }

    @Bean
    @ConditionalOnProperty(name = "nexsys.outbox.publisher", havingValue = "logging", matchIfMissing = true)
    public EventPublisher loggingEventPublisher() {
        return new LoggingEventPublisher();
    }
}
