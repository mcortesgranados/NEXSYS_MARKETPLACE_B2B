package com.nexsys.marketplace.identity.domain;

/**
 * Resultado de evaluar una accion (WF-13).
 *
 * @param allowed     {@code true} si alguna politica permite y ninguna deniega
 * @param reason      {@code ALLOW}, {@code EXPLICIT_DENY}, {@code NO_POLICY} o {@code NO_ROLES}
 * @param policyId    politica que decidio (mayor prioridad), o {@code null} si no aplico ninguna
 * @param crossTenant {@code true} si la autorizacion se apoyo en una condicion {@code crossTenant}
 * @param detail      explicacion legible para la auditoria del intento
 */
public record PolicyDecision(boolean allowed, String reason, String policyId, boolean crossTenant, String detail) {

    public static final String ALLOW = "ALLOW";
    public static final String EXPLICIT_DENY = "EXPLICIT_DENY";
    public static final String NO_POLICY = "NO_POLICY";
    public static final String NO_ROLES = "NO_ROLES";

    public static PolicyDecision allow(String policyId, boolean crossTenant, String detail) {
        return new PolicyDecision(true, ALLOW, policyId, crossTenant, detail);
    }

    public static PolicyDecision deny(String reason, String policyId, String detail) {
        return new PolicyDecision(false, reason, policyId, false, detail);
    }
}
