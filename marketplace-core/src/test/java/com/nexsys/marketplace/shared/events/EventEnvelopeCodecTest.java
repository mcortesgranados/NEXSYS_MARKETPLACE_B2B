package com.nexsys.marketplace.shared.events;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventEnvelopeCodecTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void el_sobre_viaja_como_json_con_el_payload_incrustado_y_se_decodifica_igual() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        UUID causationId = UUID.randomUUID();
        Instant occurredAt = Instant.parse("2026-12-24T15:30:45.123456Z");
        EventEnvelope original = new EventEnvelope(eventId, tenantId, "SalesOrder", aggregateId, 4,
                "OrderConfirmed", 1, "corr-12345678", causationId,
                "{\"orderId\":\"" + aggregateId + "\",\"total\":100}", occurredAt);

        String wire = EventEnvelopeCodec.toJson(original, json);
        JsonNode tree = json.readTree(wire);
        assertThat(tree.path("payload").isObject()).as("payload incrustado como objeto JSON").isTrue();
        assertThat(tree.path("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(tree.path("tenantId").asText()).isEqualTo(tenantId.toString());
        assertThat(tree.path("aggregateVersion").asInt()).isEqualTo(4);
        assertThat(tree.path("correlationId").asText()).isEqualTo("corr-12345678");
        assertThat(tree.path("causationId").asText()).isEqualTo(causationId.toString());
        assertThat(tree.path("occurredAt").asText()).isEqualTo(occurredAt.toString());

        EventEnvelope decoded = EventEnvelopeCodec.fromJson(wire, json);
        assertThat(decoded.eventId()).isEqualTo(eventId);
        assertThat(decoded.tenantId()).isEqualTo(tenantId);
        assertThat(decoded.aggregateType()).isEqualTo("SalesOrder");
        assertThat(decoded.aggregateId()).isEqualTo(aggregateId);
        assertThat(decoded.aggregateVersion()).isEqualTo(4);
        assertThat(decoded.eventType()).isEqualTo("OrderConfirmed");
        assertThat(decoded.eventVersion()).isEqualTo(1);
        assertThat(decoded.correlationId()).isEqualTo("corr-12345678");
        assertThat(decoded.causationId()).isEqualTo(causationId);
        assertThat(decoded.occurredAt()).isEqualTo(occurredAt);
        assertThat(json.readTree(decoded.payload())).isEqualTo(json.readTree(original.payload()));
    }

    @Test
    void soporta_eventos_de_plataforma_sin_tenant_y_sobre_raiz_sin_causa() {
        EventEnvelope original = new EventEnvelope(UUID.randomUUID(), null, "Tenant", UUID.randomUUID(), 1,
                "TenantProvisioned", 1, null, null, "{\"code\":\"ACME\"}", Instant.parse("2026-12-24T10:00:00Z"));
        EventEnvelope decoded = EventEnvelopeCodec.fromJson(EventEnvelopeCodec.toJson(original, json), json);
        assertThat(decoded.tenantId()).isNull();
        assertThat(decoded.correlationId()).isNull();
        assertThat(decoded.causationId()).isNull();
        assertThat(decoded.aggregateVersion()).isEqualTo(1);
    }

    @Test
    void rechaza_sobres_incompletos_o_con_version_invalida() {
        String id = "\"eventId\":\"" + UUID.randomUUID() + "\"";
        assertThatThrownBy(() -> EventEnvelopeCodec.fromJson("{" + id + "}", json))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EventEnvelopeCodec.fromJson("no-es-json", json))
                .isInstanceOf(IllegalArgumentException.class);
        // Sobre completo salvo aggregateVersion: el campo es obligatorio para ordenar y descartar proyecciones viejas.
        String sinAggregateVersion = "{" + id + ",\"aggregateType\":\"SalesOrder\",\"aggregateId\":\""
                + UUID.randomUUID() + "\",\"eventType\":\"OrderConfirmed\",\"eventVersion\":1,"
                + "\"occurredAt\":\"2026-12-24T10:00:00Z\",\"payload\":{}}";
        assertThatThrownBy(() -> EventEnvelopeCodec.fromJson(sinAggregateVersion, json))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("aggregateVersion");
        assertThatThrownBy(() -> EventEnvelopeCodec.toJson(new EventEnvelope(UUID.randomUUID(), UUID.randomUUID(),
                "SalesOrder", UUID.randomUUID(), 1, "OrderPlaced", 1, null, null, "{roto", Instant.now()), json))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EventEnvelope(UUID.randomUUID(), UUID.randomUUID(), "SalesOrder",
                UUID.randomUUID(), 0, "OrderPlaced", 1, null, null, "{}", Instant.now()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("aggregateVersion");
    }
}
