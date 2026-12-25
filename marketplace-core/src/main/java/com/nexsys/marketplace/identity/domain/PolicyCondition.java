package com.nexsys.marketplace.identity.domain;

import java.util.List;
import java.util.Objects;

/**
 * Condicion declarativa de una politica de acceso (WF-13). El JSON de {@code access_policy.condition_json}
 * se convierte a este arbol en la capa de aplicacion ({@code ConditionCodec}); aqui solo se modela y se
 * evalua, sin dependencias de JSON ni de Spring.
 *
 * <p>Tipos: {@code roleIn} (el sujeto tiene alguno de los roles), {@code in} (el atributo resuelto esta en
 * la lista), {@code attrEquals} (dos referencias son iguales), {@code tenantMatch} (el recurso declara el
 * mismo tenant del token), {@code crossTenant} (solo {@code PLATFORM_ADMIN} sobre un recurso de otro
 * tenant, con motivo obligatorio) y los combinadores {@code all} / {@code any}.</p>
 */
public record PolicyCondition(Kind kind, String left, String right, List<String> values,
                              List<PolicyCondition> children) {

    public enum Kind {
        ROLE_IN, IN, ATTR_EQUALS, TENANT_MATCH, CROSS_TENANT, ALL, ANY
    }

    public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";

    public PolicyCondition {
        Objects.requireNonNull(kind, "kind");
        values = values == null ? List.of() : List.copyOf(values);
        children = children == null ? List.of() : List.copyOf(children);
    }

    public static PolicyCondition roleIn(List<String> roles) {
        return new PolicyCondition(Kind.ROLE_IN, null, null, roles, List.of());
    }

    public static PolicyCondition in(String left, List<String> values) {
        return new PolicyCondition(Kind.IN, left, null, values, List.of());
    }

    public static PolicyCondition attrEquals(String left, String right) {
        return new PolicyCondition(Kind.ATTR_EQUALS, left, right, List.of(), List.of());
    }

    public static PolicyCondition tenantMatch() {
        return new PolicyCondition(Kind.TENANT_MATCH, null, null, List.of(), List.of());
    }

    public static PolicyCondition crossTenant(String reason) {
        return new PolicyCondition(Kind.CROSS_TENANT, null, reason, List.of(), List.of());
    }

    public static PolicyCondition all(List<PolicyCondition> children) {
        return new PolicyCondition(Kind.ALL, null, null, List.of(), children);
    }

    public static PolicyCondition any(List<PolicyCondition> children) {
        return new PolicyCondition(Kind.ANY, null, null, List.of(), children);
    }

    /** Evalua la condicion sobre el contexto; cualquier referencia sin valor hace falsa la comparacion. */
    public boolean matches(PolicyContext context) {
        return switch (kind) {
            case ROLE_IN -> values.stream().anyMatch(context::hasRole);
            case IN -> context.resolve(left)
                    .map(actual -> values.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(actual)))
                    .orElse(false);
            case ATTR_EQUALS -> context.resolve(left)
                    .flatMap(l -> context.resolve(right).map(r -> l.equalsIgnoreCase(r)))
                    .orElse(false);
            case TENANT_MATCH -> context.resolve("resource.tenantId")
                    .map(resourceTenant -> resourceTenant.equalsIgnoreCase(context.tenantId().toString()))
                    .orElse(false);
            case CROSS_TENANT -> context.hasRole(PLATFORM_ADMIN) && context.crossTenant();
            case ALL -> !children.isEmpty() && children.stream().allMatch(child -> child.matches(context));
            case ANY -> children.stream().anyMatch(child -> child.matches(context));
        };
    }

    /** {@code true} si el arbol contiene una condicion {@code crossTenant} (para auditar el acceso cruzado). */
    public boolean containsCrossTenant() {
        if (kind == Kind.CROSS_TENANT) {
            return true;
        }
        return children.stream().anyMatch(PolicyCondition::containsCrossTenant);
    }
}
