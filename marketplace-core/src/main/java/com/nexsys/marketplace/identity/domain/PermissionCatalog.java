package com.nexsys.marketplace.identity.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Catalogo de permisos del marketplace (WF-13): cada permiso es {@code recurso:accion} y la matriz
 * {@link #DEFAULT_MATRIX} fija que roles lo traen de fabrica. La matriz es la <b>politica base</b> del
 * tenant (equivalente a una {@code access_policy} {@code ALLOW} sin condicion y prioridad 0); las reglas
 * propias del tenant viven en {@code access_policy} y pueden restringir ({@code DENY}) o ampliar
 * ({@code ALLOW} con condicion) sin tocar el catalogo.
 *
 * <p>Los codigos coinciden con los que concede {@code IdentityService.grantPermission} (tabla
 * {@code permission}), de modo que {@code /me} y la autorizacion hablan el mismo idioma.</p>
 */
public enum PermissionCatalog {

    CATALOG_READ("catalog", "read"),
    CATALOG_WRITE("catalog", "write"),
    QUOTE_CREATE("quote", "create"),
    QUOTE_READ("quote", "read"),
    ORDER_CREATE("order", "create"),
    ORDER_READ("order", "read"),
    ORDER_CONFIRM("order", "confirm"),
    ORDER_CANCEL("order", "cancel"),
    DISCOUNT_APPROVE("discount", "approve"),
    INVOICE_ISSUE("invoice", "issue"),
    INVOICE_READ("invoice", "read"),
    PARTNER_READ("partner", "read"),
    PARTNER_WRITE("partner", "write"),
    CONTRACT_READ("contract", "read"),
    CONTRACT_WRITE("contract", "write"),
    USER_INVITE("user", "invite"),
    USER_ASSIGN_ROLE("user", "assign-role"),
    USER_REVOKE("user", "revoke"),
    API_CREDENTIAL_ISSUE("api-credential", "issue"),
    API_CREDENTIAL_ROTATE("api-credential", "rotate"),
    API_CREDENTIAL_REVOKE("api-credential", "revoke"),
    ACCESS_POLICY_READ("access-policy", "read"),
    ACCESS_POLICY_WRITE("access-policy", "write"),
    MANUFACTURER_READ("manufacturer", "read"),
    MANUFACTURER_WRITE("manufacturer", "write"),
    SUPPLIER_READ("supplier", "read"),
    SUPPLIER_WRITE("supplier", "write"),
    INVENTORY_READ("inventory", "read"),
    INVENTORY_WRITE("inventory", "write"),
    PRICING_READ("pricing", "read"),
    PRICING_WRITE("pricing", "write"),
    AUDIT_READ("audit", "read"),
    AUDIT_VERIFY("audit", "verify"),
    SUBSCRIPTION_READ("subscription", "read"),
    SUBSCRIPTION_WRITE("subscription", "write"),
    SUBSCRIPTION_CANCEL("subscription", "cancel"),
    RENEWAL_READ("renewal", "read"),
    RENEWAL_WRITE("renewal", "write"),
    TENANT_CREATE("tenant", "create"),
    TENANT_READ("tenant", "read"),
    SHIPMENT_READ("shipment", "read"),
    SHIPMENT_WRITE("shipment", "write"),
    RMA_READ("rma", "read"),
    RMA_WRITE("rma", "write");

    private final String resource;
    private final String action;

    PermissionCatalog(String resource, String action) {
        this.resource = resource;
        this.action = action;
    }

    public String resource() {
        return resource;
    }

    public String action() {
        return action;
    }

    public String code() {
        return resource + ":" + action;
    }

    /** Matriz rol x accion de fabrica (WF-13). Inmutable; se documenta en 06 §7 y 05 §7.2. */
    private static final Map<String, Set<PermissionCatalog>> DEFAULT_MATRIX = buildDefaultMatrix();

    private static Map<String, Set<PermissionCatalog>> buildDefaultMatrix() {
        Map<String, Set<PermissionCatalog>> matrix = new LinkedHashMap<>();
        matrix.put("PLATFORM_ADMIN", Set.of(TENANT_CREATE, TENANT_READ, CATALOG_READ));
        matrix.put(Role.ADMIN, Set.of(
                USER_INVITE, USER_ASSIGN_ROLE, USER_REVOKE,
                API_CREDENTIAL_ISSUE, API_CREDENTIAL_ROTATE, API_CREDENTIAL_REVOKE,
                ACCESS_POLICY_READ, ACCESS_POLICY_WRITE, AUDIT_READ, AUDIT_VERIFY, MANUFACTURER_READ, MANUFACTURER_WRITE, SUPPLIER_READ, SUPPLIER_WRITE,
                CATALOG_READ, CATALOG_WRITE, QUOTE_CREATE, QUOTE_READ, ORDER_CREATE, ORDER_READ, ORDER_CONFIRM, ORDER_CANCEL,
                DISCOUNT_APPROVE, INVOICE_ISSUE, INVOICE_READ, PARTNER_READ, PARTNER_WRITE, CONTRACT_READ, CONTRACT_WRITE,
                PRICING_READ, PRICING_WRITE, INVENTORY_READ, INVENTORY_WRITE,
                SUBSCRIPTION_READ, SUBSCRIPTION_WRITE, SUBSCRIPTION_CANCEL, RENEWAL_READ, RENEWAL_WRITE,
                SHIPMENT_READ, SHIPMENT_WRITE, RMA_READ, RMA_WRITE));
        matrix.put("SALES_MANAGER", Set.of(
                CATALOG_READ, CATALOG_WRITE, QUOTE_CREATE, QUOTE_READ, ORDER_CREATE, ORDER_READ, ORDER_CONFIRM, ORDER_CANCEL,
                DISCOUNT_APPROVE, PARTNER_READ, PARTNER_WRITE, MANUFACTURER_READ, MANUFACTURER_WRITE, SUPPLIER_READ, SUPPLIER_WRITE,
                CONTRACT_READ, CONTRACT_WRITE, PRICING_READ, PRICING_WRITE, INVENTORY_READ, INVENTORY_WRITE,
                SUBSCRIPTION_READ, SUBSCRIPTION_WRITE, SUBSCRIPTION_CANCEL, RENEWAL_READ, RENEWAL_WRITE,
                SHIPMENT_READ, SHIPMENT_WRITE, RMA_READ, RMA_WRITE));
        matrix.put(Role.SALES, Set.of(
                CATALOG_READ, QUOTE_CREATE, QUOTE_READ, ORDER_CREATE, ORDER_READ, ORDER_CONFIRM, ORDER_CANCEL,
                PARTNER_READ, MANUFACTURER_READ, SUPPLIER_READ, CONTRACT_READ, PRICING_READ, PRICING_WRITE, INVENTORY_READ, SUBSCRIPTION_READ, SUBSCRIPTION_WRITE, RENEWAL_READ, RENEWAL_WRITE,
                SHIPMENT_READ, RMA_READ));
        matrix.put("FINANCE", Set.of(INVOICE_ISSUE, INVOICE_READ, ORDER_READ, CATALOG_READ, PRICING_READ, INVENTORY_READ, SUBSCRIPTION_READ, RENEWAL_READ, SHIPMENT_READ, RMA_READ));
        matrix.put("RESELLER", Set.of(CATALOG_READ, QUOTE_CREATE, QUOTE_READ, ORDER_CREATE, ORDER_READ, PARTNER_READ, MANUFACTURER_READ, SUPPLIER_READ, CONTRACT_READ, PRICING_READ, PRICING_WRITE, INVENTORY_READ, SUBSCRIPTION_READ, RENEWAL_READ));
        matrix.put("VIEWER", Set.of(CATALOG_READ, PRICING_READ, INVENTORY_READ));
        return Map.copyOf(matrix);
    }

    /** Copia inmutable de la matriz base: rol (mayusculas) → permisos. */
    public static Map<String, Set<PermissionCatalog>> defaultMatrix() {
        return DEFAULT_MATRIX;
    }

    /** Permisos de fabrica de un rol; vacio si el rol no esta en la matriz. */
    public static Set<PermissionCatalog> permissionsOf(String role) {
        if (role == null) {
            return Set.of();
        }
        return DEFAULT_MATRIX.getOrDefault(role.trim().toUpperCase(Locale.ROOT), Set.of());
    }

    /**
     * Candidatas de la politica base para los roles del sujeto y la accion pedida: una por rol que
     * traiga el permiso.
     */
    public static List<PolicyCandidate> defaultCandidates(Set<String> roles, String resource, String action) {
        List<PolicyCandidate> candidates = new ArrayList<>();
        if (roles == null) {
            return candidates;
        }
        for (String role : roles) {
            String normalized = role == null ? null : role.trim().toUpperCase(Locale.ROOT);
            if (normalized == null) {
                continue;
            }
            boolean granted = permissionsOf(normalized).stream()
                    .anyMatch(permission -> permission.resource.equals(resource) && permission.action.equals(action));
            if (granted) {
                candidates.add(PolicyCandidate.catalog(normalized, resource, action));
            }
        }
        return candidates;
    }
}
