package com.nexsys.marketplace.identity.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.identity.domain.AccessPolicy;
import com.nexsys.marketplace.identity.domain.PolicyEffect;

import java.time.Instant;
import java.util.UUID;

/** Politica de acceso tal como la devuelve la API (WF-13). */
public record AccessPolicyResponse(
        UUID id,
        String subject,
        String resource,
        String action,
        JsonNode condition,
        PolicyEffect effect,
        int priority,
        boolean enabled,
        Instant validFrom,
        Instant validTo,
        String description,
        Instant createdAt) {

    public static AccessPolicyResponse from(AccessPolicy policy, JsonNode condition) {
        return new AccessPolicyResponse(
                policy.getId(),
                policy.getSubject(),
                policy.getResource(),
                policy.getAction(),
                condition,
                policy.getEffect(),
                policy.getPriority(),
                policy.isEnabled(),
                policy.getValidFrom(),
                policy.getValidTo(),
                policy.getDescription(),
                policy.getCreatedAt());
    }
}
