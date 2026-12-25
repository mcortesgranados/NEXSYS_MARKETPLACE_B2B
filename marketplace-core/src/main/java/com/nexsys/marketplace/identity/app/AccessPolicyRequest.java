package com.nexsys.marketplace.identity.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.nexsys.marketplace.identity.domain.PolicyEffect;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Alta de una politica de acceso del tenant (WF-13).
 *
 * @param subject     {@code *}, {@code role:CODE}, {@code user:<uuid>} o {@code sub:<idp_subject>}
 * @param condition   arbol JSON de condicion (vease {@code ConditionCodec}); {@code null} = sin condicion
 * @param priority    0..1000; mayor gana entre varias {@code ALLOW}; {@code DENY} prevalece siempre
 */
public record AccessPolicyRequest(
        @NotBlank @Size(max = 120) String subject,
        @NotBlank @Size(max = 64) String resource,
        @NotBlank @Size(max = 32) String action,
        JsonNode condition,
        @NotNull PolicyEffect effect,
        @Min(0) @Max(1000) Integer priority,
        @Size(max = 400) String description,
        Instant validFrom,
        Instant validTo) {
}
