package com.nexsys.marketplace.identity.domain;

import java.util.Comparator;
import java.util.List;

/**
 * Evaluador de politicas de acceso (WF-13, 05 §7.2). Reglas, en este orden:
 *
 * <ol>
 *   <li>Un sujeto sin roles no pasa: {@code NO_ROLES} (el llamador lo traduce a {@code 403 FORBIDDEN}).</li>
 *   <li>Una politica {@code DENY} que aplique (sujeto + condicion) deniega siempre: {@code EXPLICIT_DENY}.</li>
 *   <li>Una politica {@code ALLOW} que aplique permite (gana la de mayor prioridad): {@code ALLOW}.</li>
 *   <li>Si nada aplica, se deniega: {@code NO_POLICY} (por defecto: denegar).</li>
 * </ol>
 */
public final class PolicyEvaluator {

    private PolicyEvaluator() {
    }

    public static PolicyDecision evaluate(PolicyContext context, List<PolicyCandidate> candidates) {
        if (context.roles().isEmpty()) {
            return PolicyDecision.deny(PolicyDecision.NO_ROLES, null,
                    "El sujeto no tiene roles en el tenant");
        }
        List<PolicyCandidate> applicable = candidates == null ? List.of() : candidates.stream()
                .filter(candidate -> candidate.appliesTo(context))
                .filter(candidate -> candidate.condition() == null || candidate.condition().matches(context))
                .sorted(Comparator.comparingInt(PolicyCandidate::priority).reversed())
                .toList();

        PolicyCandidate deny = applicable.stream()
                .filter(candidate -> candidate.effect() == PolicyEffect.DENY)
                .findFirst()
                .orElse(null);
        if (deny != null) {
            return PolicyDecision.deny(PolicyDecision.EXPLICIT_DENY, deny.policyId(),
                    "La politica " + deny.policyId() + " deniega la accion");
        }
        PolicyCandidate allow = applicable.stream()
                .filter(candidate -> candidate.effect() == PolicyEffect.ALLOW)
                .findFirst()
                .orElse(null);
        if (allow != null) {
            boolean crossTenant = context.crossTenant()
                    && allow.condition() != null && allow.condition().containsCrossTenant();
            return PolicyDecision.allow(allow.policyId(), crossTenant,
                    "La politica " + allow.policyId() + " permite la accion");
        }
        return PolicyDecision.deny(PolicyDecision.NO_POLICY, null,
                "Ninguna politica permite la accion");
    }
}
