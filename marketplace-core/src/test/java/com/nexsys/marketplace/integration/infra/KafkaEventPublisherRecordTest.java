package com.nexsys.marketplace.integration.infra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KafkaEventPublisherRecordTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void construye_el_registro_con_topico_canonico_clave_tenant_agregado_y_cabeceras() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        EventEnvelope event = new EventEnvelope(eventId, tenantId, "SalesOrder", aggregateId, 3,
                "OrderConfirmed", 1, "corr-12345678", null,
                "{\"orderId\":\"" + aggregateId + "\"}", Instant.parse("2026-12-24T10:00:00Z"));

        ProducerRecord<String, String> record = KafkaEventPublisher.toRecord(event, json);

        assertThat(record.topic()).isEqualTo("nexsys.ordering.order-confirmed.v1");
        assertThat(record.key()).isEqualTo(tenantId + ":" + aggregateId);
        assertThat(header(record, "eventId")).isEqualTo(eventId.toString());
        assertThat(header(record, "eventType")).isEqualTo("OrderConfirmed");
        assertThat(header(record, "eventVersion")).isEqualTo("1");
        assertThat(header(record, "aggregateVersion")).isEqualTo("3");
        assertThat(header(record, "correlationId")).isEqualTo("corr-12345678");
        assertThat(header(record, "tenantId")).isEqualTo(tenantId.toString());
        JsonNode value = json.readTree(record.value());
        assertThat(value.path("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(value.path("aggregateVersion").asInt()).isEqualTo(3);
        assertThat(value.path("correlationId").asText()).isEqualTo("corr-12345678");
        assertThat(value.path("payload").path("orderId").asText()).isEqualTo(aggregateId.toString());
    }

    @Test
    void exige_bootstrap_servers_no_vacio() {
        assertThatThrownBy(() -> new KafkaEventPublisher(" ", json))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        assertThat(header).as("cabecera %s", name).isNotNull();
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
