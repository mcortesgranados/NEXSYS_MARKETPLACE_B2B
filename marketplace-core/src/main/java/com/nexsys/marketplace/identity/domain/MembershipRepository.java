package com.nexsys.marketplace.identity.domain;

import java.util.List;
import java.util.UUID;

/**
 * Puerto de las relaciones RBAC {@code user_role} y {@code role_permission} (WF-12). Las consultas
 * corren con {@code app.tenant_id} fijado por la transaccion, de modo que un usuario nunca resuelve
 * roles ni permisos de otro tenant.
 */
public interface MembershipRepository {

    boolean hasRole(UUID userId, UUID roleId);

    void assignRole(UUID tenantId, UUID userId, UUID roleId, UUID assignedBy);

    boolean hasPermission(UUID roleId, UUID permissionId);

    void grantPermission(UUID tenantId, UUID roleId, UUID permissionId);

    List<String> roleCodes(UUID userId);

    List<String> permissionCodes(UUID userId);
}
