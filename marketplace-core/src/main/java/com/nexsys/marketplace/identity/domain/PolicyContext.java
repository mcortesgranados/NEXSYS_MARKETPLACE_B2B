package com.nexsys.marketplace.identity.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Sujeto y recurso sobre los que se evalua una {@link AccessPolicy} (WF-13).
 *
 * <p>Los atributos usan referencias con prefijo: {@code actor.*} (identidad y atributos del sujeto, como
 * {@code actor.partnerId}), {@code tenant.id} (tenant del token) y {@code resource.*} (atributos que el
 * recurso declara al aspecto mediante {@link com.nexsys.marketplace.shared.security.PolicyAttributes}).
 * Una referencia sin prefijo se trata como literal.</p>
 */
public record PolicyContext(UUID tenantId, UUID actorId, String subject, Set<String> roles,
                            Map<String, Object> attributes) {

    public PolicyContext {
        Objects.requireNonNull(tenantId, "tenantId");
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /** Resuelve una referencia ({@code actor.x}, {@code resource.x}, {@code tenant.id}) o la devuelve literal. */
    public Optional<String> resolve(String reference) {
        if (reference == null || reference.isBlank()) {
            return Optional.empty();
        }
        String value = reference.trim();
        if (value.startsWith("actor.") || value.startsWith("resource.") || value.startsWith("tenant.")) {
            Object resolved = attributes.get(value);
            return resolved == null ? Optional.empty() : Optional.of(String.valueOf(resolved));
        }
        return Optional.of(value);
    }

    public boolean hasRole(String role) {
        return role != null && roles.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    /** {@code true} si el recurso declara un tenant distinto al del token. */
    public boolean crossTenant() {
        Object resourceTenant = attributes.get("resource.tenantId");
        return resourceTenant != null && !tenantId.toString().equalsIgnoreCase(String.valueOf(resourceTenant));
    }
}
