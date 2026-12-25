package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.UserAccount;
import com.nexsys.marketplace.shared.audit.AuditPayload;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Vista HTTP de una cuenta de usuario (WF-12). Nunca incluye hash ni secreto alguno. */
public record UserResponse(
        UUID id,
        UUID tenantId,
        String email,
        String displayName,
        String status,
        int tokenVersion,
        List<String> roles) implements AuditPayload {

    public static UserResponse from(UserAccount user, List<String> roles) {
        return new UserResponse(
                user.getId(),
                user.getTenantId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getStatus().name(),
                user.getTokenVersion(),
                roles == null ? List.of() : List.copyOf(roles));
    }

    /** Resumen que se sella en {@code after_json} / {@code after_hash} de la auditoria (WF-14). */
    @Override
    public Map<String, Object> auditPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id.toString());
        payload.put("email", email);
        payload.put("status", status);
        payload.put("tokenVersion", tokenVersion);
        payload.put("roles", roles);
        return payload;
    }
}
