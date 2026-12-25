package com.nexsys.marketplace.audit.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexsys.marketplace.audit.domain.AuditEvent;

import java.time.Instant;
import java.util.UUID;

/** Evento de auditoria tal como lo devuelve {@code GET /api/v1/audit-events} (WF-14). */
public record AuditEventResponse(
        UUID id,
        Long sequence,
        String action,
        String resourceType,
        UUID resourceId,
        UUID actorId,
        Instant occurredAt,
        String correlationId,
        String hash,
        String previousHash,
        JsonNode before,
        JsonNode after) {

    public static AuditEventResponse from(AuditEvent event, ObjectMapper objectMapper) {
        return new AuditEventResponse(
                event.getId(),
                event.getSequence(),
                event.getAction(),
                event.getResourceType(),
                event.getResourceId(),
                event.getActorId(),
                event.getOccurredAt(),
                event.getCorrelationId(),
                event.getHash(),
                event.getPreviousHash(),
                readTree(objectMapper, event.getBeforeJson()),
                readTree(objectMapper, event.getAfterJson()));
    }

    private static JsonNode readTree(ObjectMapper objectMapper, String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception unreadable) {
            return null;
        }
    }
}
