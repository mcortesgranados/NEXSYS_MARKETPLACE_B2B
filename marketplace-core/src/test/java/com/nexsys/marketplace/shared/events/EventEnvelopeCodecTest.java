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
        Instant occurredAt = Instant.parse("2026-12-24T15:30:45.123456Z");
        EventEnvelope original = new EventEnvelope(eventId, tenantId, "SalesOrder", aggregateId,
                "OrderConfirmed", 1, "{\"orderId\":\"" + aggregateId + "\",\"total\":100}", occurredAt);

        String wire = EventEnvelopeCodec.toJson(original, json);
        JsonNode tree = json.readTree(wire);
        assertThat(tree.path("payload").isObject()).as("payload incrustado como objeto JSON").isTrue();
        assertThat(tree.path("eventId").asText()).isEqualTo(eventId.toString());
        assertThat(tree.path("tenantId").asText()).isEqualTo(tenantId.toString());
        assertThat(tree.path("occurredAt").asText()).isEqualTo(occurredAt.toString());

        EventEnvelope decoded = EventEnvelopeCodec.fromJson(wire, json);
        assertThat(decoded.eventId()).isEqualTo(eventId);
        assertThat(decoded.tenantId()).isEqualTo(tenantId);
        assertThat(decoded.aggregateType()).isEqualTo("SalesOrder");
        assertThat(decoded.aggregateId()).isEqualTo(aggregateId);
        assertThat(decoded.eventType()).isEqualTo("OrderConfirmed");
        assertThat(decoded.eventVersion()).isEqualTo(1);
        assertThat(decoded.occurredAt()).isEqualTo(occurredAt);
        assertThat(json.readTree(decoded.payload())).isEqualTo(json.readTree(original.payload()));
    }

    @Test
    void soporta_eventos_de_plataforma_sin_tenant() {
        EventEnvelope original = new EventEnvelope(UUID.randomUUID(), null, "Tenant", UUID.randomUUID(),
                "TenantProvisioned", 1, "{\"code\":\"ACME\"}", Instant.parse("2026-12-24T10:00:00Z"));
        EventEnvelope decoded = EventEnvelopeCodec.fromJson(EventEnvelopeCodec.toJson(original, json), json);
        assertThat(decoded.tenantId()).isNull();
    }

    @Test
    void rechaza_sobres_incompletos() {
        assertThatThrownBy(() -> EventEnvelopeCodec.fromJson("{\"eventId\":\"" + UUID.randomUUID() + "\"}", json))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EventEnvelopeCodec.fromJson("no-es-json", json))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EventEnvelopeCodec.toJson(new EventEnvelope(UUID.randomUUID(), UUID.randomUUID(),
                "SalesOrder", UUID.randomUUID(), "OrderPlaced", 1, "{roto", Instant.now()), json))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
