package com.nexsys.marketplace.identity.domain;

import java.util.Objects;

/**
 * Politica ya resuelta y lista para evaluar (WF-13). Se construye desde {@code access_policy}
 * ({@code policyId} = id de la fila) o desde la matriz base de {@link PermissionCatalog}
 * ({@code policyId} = {@code "catalog:ROL:recurso:accion"}).
 *
 * @param subject  {@code *}, {@code role:CODE}, {@code user:<uuid>} o {@code sub:<idp_subject>}
 * @param priority mayor gana cuando varias politicas permiten; {@code DENY} gana siempre
 */
public record PolicyCandidate(String policyId, String subject, PolicyEffect effect,
                              PolicyCondition condition, int priority) {

    public PolicyCandidate {
        Objects.requireNonNull(policyId, "policyId");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(effect, "effect");
    }

    /** Politica base del catalogo (ALLOW sin condicion, prioridad minima). */
    public static PolicyCandidate catalog(String role, String resource, String action) {
        return new PolicyCandidate("catalog:" + role + ":" + resource + ":" + action,
                "role:" + role, PolicyEffect.ALLOW, null, 0);
    }

    /** {@code true} si la politica se aplica al sujeto del contexto. */
    public boolean appliesTo(PolicyContext context) {
        if ("*".equals(subject)) {
            return true;
        }
        if (subject.startsWith("role:")) {
            return context.hasRole(subject.substring("role:".length()));
        }
        if (subject.startsWith("user:")) {
            return context.actorId() != null
                    && context.actorId().toString().equalsIgnoreCase(subject.substring("user:".length()));
        }
        if (subject.startsWith("sub:")) {
            return context.subject() != null && context.subject().equals(subject.substring("sub:".length()));
        }
        return false;
    }
}
