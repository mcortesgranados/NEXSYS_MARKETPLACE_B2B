package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.MembershipRepository;
import com.nexsys.marketplace.identity.domain.Permission;
import com.nexsys.marketplace.identity.domain.PermissionRepository;
import com.nexsys.marketplace.identity.domain.Role;
import com.nexsys.marketplace.identity.domain.RoleRepository;
import com.nexsys.marketplace.identity.domain.UserAccount;
import com.nexsys.marketplace.identity.domain.UserAccountRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.outbox.app.OutboxWriter;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Casos de uso de identidad del tenant (WF-12): invitar, asignar rol, revocar acceso, conceder
 * permisos a un rol y resolver la identidad efectiva ({@code /me}).
 *
 * <p>El tenant sale siempre de {@link TenantContextHolder} (claim {@code tid}), nunca del cuerpo. Los
 * eventos {@code UserInvited}, {@code RoleAssigned} y {@code AccessRevoked} se escriben con
 * {@link OutboxWriter} en la misma transaccion que el cambio; el {@code aggregateVersion} incremental
 * del {@code UserAccount} lo asigna el propio writer.</p>
 */
@Service
public class IdentityService {

    static final int EVENT_VERSION = 1;

    private final UserAccountRepository users;
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final MembershipRepository memberships;
    private final OutboxWriter outboxWriter;

    public IdentityService(UserAccountRepository users, RoleRepository roles, PermissionRepository permissions,
                           MembershipRepository memberships, OutboxWriter outboxWriter) {
        this.users = users;
        this.roles = roles;
        this.permissions = permissions;
        this.memberships = memberships;
        this.outboxWriter = outboxWriter;
    }

    @Transactional
    @Audited(action = "UserInvited", resourceType = "UserAccount")
    public UserResponse invite(InviteUserRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String email = request.email() == null ? null : request.email().trim().toLowerCase();
        if (email != null && users.existsByEmail(tenantId, email)) {
            throw new DomainException(ErrorCode.CONFLICT, "Ya existe un usuario con ese correo en el tenant");
        }
        UserAccount user = UserAccount.invite(UUID.randomUUID(), tenantId, request.email(), request.displayName(), actorId);
        if (request.idpSubject() != null && !request.idpSubject().isBlank()) {
            user.bindIdpSubject(request.idpSubject());
        }
        UserAccount saved = users.save(user);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", saved.getId().toString());
        payload.put("email", saved.getEmail());
        payload.put("status", saved.getStatus().name());
        outboxWriter.append(tenantId, "UserAccount", saved.getId(), "UserInvited", EVENT_VERSION, payload);
        return UserResponse.from(saved, List.of());
    }

    @Transactional
    @Audited(action = "RoleAssigned", resourceType = "UserAccount")
    public UserResponse assignRole(UUID userId, AssignRoleRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        UserAccount user = load(tenantId, userId);
        Role role = ensureRole(tenantId, Role.normalizeCode(request.roleCode()), actorId);
        if (!memberships.hasRole(userId, role.getId())) {
            memberships.assignRole(tenantId, userId, role.getId(), actorId);
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId.toString());
            payload.put("roleCode", role.getCode());
            payload.put("assignedBy", actorId == null ? "" : actorId.toString());
            outboxWriter.append(tenantId, "UserAccount", userId, "RoleAssigned", EVENT_VERSION, payload);
        }
        return UserResponse.from(user, memberships.roleCodes(userId));
    }

    @Transactional
    @Audited(action = "AccessRevoked", resourceType = "UserAccount")
    public UserResponse revokeAccess(UUID userId, RevokeAccessRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        UserAccount user = load(tenantId, userId);
        user.suspend(actorId);
        int tokenVersion = user.revokeSessions(actorId);
        UserAccount saved = users.save(user);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", userId.toString());
        payload.put("reason", request.reason() == null ? "" : request.reason());
        payload.put("tokenVersion", tokenVersion);
        outboxWriter.append(tenantId, "UserAccount", userId, "AccessRevoked", EVENT_VERSION, payload);
        return UserResponse.from(saved, memberships.roleCodes(userId));
    }

    /**
     * Concede un permiso ({@code recurso:accion}) a un rol del tenant, creando rol y permiso si no
     * existen. Es la base sobre la que WF-13 construye {@code PermissionCatalog}.
     */
    @Transactional
    public void grantPermission(String roleCode, String permissionCode, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        Role role = ensureRole(tenantId, Role.normalizeCode(roleCode), actorId);
        String code = Permission.normalizeCode(permissionCode);
        Permission permission = permissions.findByCode(tenantId, code).orElseGet(
                () -> permissions.save(Permission.create(UUID.randomUUID(), tenantId, code)));
        if (!memberships.hasPermission(role.getId(), permission.getId())) {
            memberships.grantPermission(tenantId, role.getId(), permission.getId());
        }
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId, String subject) {
        UserAccount user = load(TenantContextHolder.require(), userId);
        return new MeResponse(
                user.getId(),
                user.getTenantId(),
                subject,
                user.getEmail(),
                user.getDisplayName(),
                user.getStatus().name(),
                memberships.roleCodes(userId),
                memberships.permissionCodes(userId));
    }

    @Transactional(readOnly = true)
    public UserResponse find(UUID userId) {
        UserAccount user = load(TenantContextHolder.require(), userId);
        return UserResponse.from(user, memberships.roleCodes(userId));
    }

    private Role ensureRole(UUID tenantId, String code, UUID actorId) {
        return roles.findByCode(tenantId, code).orElseGet(
                () -> roles.save(Role.create(UUID.randomUUID(), tenantId, code, code, null, actorId)));
    }

    private UserAccount load(UUID tenantId, UUID userId) {
        return users.findById(tenantId, userId)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Usuario no encontrado: " + userId));
    }
}
