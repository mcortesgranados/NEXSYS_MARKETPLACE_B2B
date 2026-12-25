package com.nexsys.marketplace.shared.events;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.util.UUID;

/**
 * Serializacion JSON del sobre de evento que viaja por Kafka (WF-30).
 *
 * <p>El payload se incrusta como objeto JSON (no como cadena escapada) para que el mensaje sea legible
 * en el broker; al decodificar se vuelve a serializar como cadena, que es la representacion que usa
 * {@link EventEnvelope#payload()}. Las fechas van en ISO-8601 UTC. {@code correlationId} y
 * {@code causationId} son opcionales en el JSON (nulo si el evento no tiene causa previa o viene de
 * una fila antigua); {@code aggregateVersion} es obligatorio y debe ser &gt;= 1.</p>
 */
public final class EventEnvelopeCodec {

    private EventEnvelopeCodec() {
    }

    public static String toJson(EventEnvelope event, ObjectMapper objectMapper) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("eventId", event.eventId().toString());
            if (event.tenantId() == null) {
                root.putNull("tenantId");
            } else {
                root.put("tenantId", event.tenantId().toString());
            }
            root.put("aggregateType", event.aggregateType());
            root.put("aggregateId", event.aggregateId().toString());
            root.put("aggregateVersion", event.aggregateVersion());
            root.put("eventType", event.eventType());
            root.put("eventVersion", event.eventVersion());
            if (event.correlationId() == null) {
                root.putNull("correlationId");
            } else {
                root.put("correlationId", event.correlationId());
            }
            if (event.causationId() == null) {
                root.putNull("causationId");
            } else {
                root.put("causationId", event.causationId().toString());
            }
            root.put("occurredAt", event.occurredAt().toString());
            JsonNode payloadNode = objectMapper.readTree(event.payload());
            root.set("payload", payloadNode == null ? objectMapper.nullNode() : payloadNode);
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("El evento " + event.eventId() + " no se puede serializar a JSON", invalid);
        }
    }

    public static EventEnvelope fromJson(String json, ObjectMapper objectMapper) {
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("El mensaje de evento no es un objeto JSON");
            }
            JsonNode tenant = root.get("tenantId");
            UUID tenantId = tenant == null || tenant.isNull() ? null : UUID.fromString(tenant.asText());
            JsonNode payload = root.get("payload");
            String payloadJson = payload == null || payload.isNull()
                    ? "null"
                    : payload.isTextual() ? payload.asText() : objectMapper.writeValueAsString(payload);
            return new EventEnvelope(
                    UUID.fromString(required(root, "eventId")),
                    tenantId,
                    required(root, "aggregateType"),
                    UUID.fromString(required(root, "aggregateId")),
                    requiredInt(root, "aggregateVersion"),
                    required(root, "eventType"),
                    requiredInt(root, "eventVersion"),
                    optionalText(root, "correlationId"),
                    optionalUuid(root, "causationId"),
                    payloadJson,
                    Instant.parse(required(root, "occurredAt")));
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("El mensaje de evento no es un JSON valido", invalid);
        }
    }

    private static String required(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new IllegalArgumentException("Falta el campo obligatorio '" + field + "' en el sobre del evento");
        }
        return value.asText();
    }

    private static int requiredInt(JsonNode root, String field) {
        JsonNode value = root.get(field);
        if (value == null || value.isNull() || !value.isNumber()) {
            throw new IllegalArgumentException("Falta el campo obligatorio '" + field + "' en el sobre del evento");
        }
        return value.asInt();
    }

    private static String optionalText(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value == null || value.isNull() || value.asText().isBlank() ? null : value.asText();
    }

    private static UUID optionalUuid(JsonNode root, String field) {
        String text = optionalText(root, field);
        return text == null ? null : UUID.fromString(text);
    }
}
