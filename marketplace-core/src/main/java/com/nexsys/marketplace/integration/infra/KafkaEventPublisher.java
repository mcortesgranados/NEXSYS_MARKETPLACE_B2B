package com.nexsys.marketplace.integration.infra;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.integration.domain.EventPublisher;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.events.EventEnvelopeCodec;
import com.nexsys.marketplace.shared.events.TopicResolver;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publicador Kafka del relay (WF-30) usando {@code kafka-clients} directamente (sin Spring Kafka).
 *
 * <p>Publica en el topico canonico {@link TopicResolver#topicFor(EventEnvelope)}, con clave
 * {@code tenantId:aggregateId} para conservar el orden por agregado, y confirma con {@code acks=all}
 * e idempotencia del productor. {@link #publish} espera la confirmacion del broker: solo entonces el
 * relay marca {@code PUBLISHED}; si el envio falla o expira, el relay lo trata como intento fallido.</p>
 *
 * <p>El productor se crea de forma perezosa para que un arranque sin broker no falle hasta el primer
 * envio. En pruebas unitarias se valida {@link #toRecord(EventEnvelope, ObjectMapper)} sin conexion;
 * la prueba con Testcontainers Kafka solo corre cuando hay Docker.</p>
 */
public class KafkaEventPublisher implements EventPublisher, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);
    private static final long SEND_TIMEOUT_SECONDS = 15;
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5);

    private final String bootstrapServers;
    private final ObjectMapper objectMapper;
    private volatile Producer<String, String> producer;

    public KafkaEventPublisher(String bootstrapServers, ObjectMapper objectMapper) {
        if (bootstrapServers == null || bootstrapServers.isBlank()) {
            throw new IllegalArgumentException("nexsys.outbox.kafka.bootstrap-servers no puede estar vacio");
        }
        this.bootstrapServers = bootstrapServers;
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void publish(EventEnvelope envelope) {
        ProducerRecord<String, String> record = toRecord(envelope, objectMapper);
        try {
            RecordMetadata metadata = producer().send(record).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            log.debug("kafka-published topic={} partition={} offset={} key={} eventId={}",
                    metadata.topic(), metadata.partition(), metadata.offset(), record.key(), envelope.eventId());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Publicacion Kafka interrumpida para el evento " + envelope.eventId(), interrupted);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("No se pudo publicar el evento " + envelope.eventId()
                    + " en " + record.topic(), failure);
        }
    }

    static ProducerRecord<String, String> toRecord(EventEnvelope envelope, ObjectMapper objectMapper) {
        ProducerRecord<String, String> record = new ProducerRecord<>(
                TopicResolver.topicFor(envelope),
                envelope.partitionKey(),
                EventEnvelopeCodec.toJson(envelope, objectMapper));
        addHeader(record, "eventId", envelope.eventId().toString());
        addHeader(record, "eventType", envelope.eventType());
        addHeader(record, "eventVersion", Integer.toString(envelope.eventVersion()));
        addHeader(record, "aggregateVersion", Integer.toString(envelope.aggregateVersion()));
        addHeader(record, "tenantId", envelope.tenantId() == null ? "" : envelope.tenantId().toString());
        addHeader(record, "correlationId", envelope.correlationId() == null ? "" : envelope.correlationId());
        return record;
    }

    private static void addHeader(ProducerRecord<String, String> record, String name, String value) {
        for (Header header : record.headers()) {
            if (header.key().equals(name)) {
                return;
            }
        }
        record.headers().add(name, value.getBytes(StandardCharsets.UTF_8));
    }

    private Producer<String, String> producer() {
        Producer<String, String> current = producer;
        if (current == null) {
            synchronized (this) {
                current = producer;
                if (current == null) {
                    current = new KafkaProducer<>(producerConfiguration());
                    producer = current;
                }
            }
        }
        return current;
    }

    private Map<String, Object> producerConfiguration() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        config.put(ProducerConfig.CLIENT_ID_CONFIG, "nexsys-outbox-relay");
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5_000);
        config.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5_000);
        config.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000);
        return config;
    }

    @Override
    public void close() {
        Producer<String, String> current = producer;
        if (current != null) {
            producer = null;
            current.close(CLOSE_TIMEOUT);
        }
    }
}
