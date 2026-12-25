package com.nexsys.marketplace.support;

import com.nexsys.marketplace.identity.app.AssignRoleRequest;
import com.nexsys.marketplace.identity.app.IdentityService;
import com.nexsys.marketplace.identity.app.InviteUserRequest;
import com.nexsys.marketplace.identity.app.UserResponse;
import com.nexsys.marketplace.identity.security.LocalTokenIssuer;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import com.nexsys.marketplace.tenancy.app.CreateTenantRequest;
import com.nexsys.marketplace.tenancy.app.TenantService;
import com.nexsys.marketplace.tenancy.domain.TenantType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ayudante de autenticacion para pruebas HTTP (WF-12): crea usuarios reales con
 * {@link IdentityService} (bajo el ambito de tenant) y emite JWT con el {@link LocalTokenIssuer}
 * firmados con el secreto de prueba. No hay cabeceras de sustitucion: la peticion viaja con
 * {@code Authorization: Bearer} y pasa por la misma cadena de seguridad que en produccion
 * (resource server, claim {@code tid}, {@code token_version}).
 */
public class TestAuth {

    /** Identidad de prueba: usuario local, sujeto del IdP, tenant y token emitido. */
    public record Actor(UUID userId, String subject, UUID tenantId, String token) {

        public String bearer() {
            return "Bearer " + token;
        }
    }

    private final IdentityService identityService;
    private final TenantService tenantService;
    private final LocalTokenIssuer issuer;
    private final Map<String, Actor> cached = new ConcurrentHashMap<>();
    private volatile Actor platformAdmin;

    public TestAuth(IdentityService identityService, TenantService tenantService, LocalTokenIssuer issuer) {
        this.identityService = identityService;
        this.tenantService = tenantService;
        this.issuer = issuer;
    }

    /** Actor estable por tenant (y conjunto de roles) dentro del contexto de prueba. */
    public Actor actorFor(UUID tenantId, String... roles) {
        String effectiveRoles = roles == null || roles.length == 0 ? "SALES" : String.join(",", roles);
        return cached.computeIfAbsent(tenantId + "|" + effectiveRoles, key -> newActor(tenantId, roles));
    }

    /** Actor nuevo en cada llamada: para pruebas que revocan tokens o necesitan otra cuenta. */
    public Actor newActor(UUID tenantId, String... roles) {
        String[] effective = roles == null || roles.length == 0 ? new String[]{"SALES"} : roles;
        try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            String subject = "idp-" + suffix;
            UserResponse user = identityService.invite(new InviteUserRequest(
                    "user-" + suffix + "@test.local", "Usuario " + suffix, subject), null);
            for (String role : effective) {
                identityService.assignRole(user.id(), new AssignRoleRequest(role), user.id());
            }
            String token = issuer.issue(tenantId, subject, List.of(effective), user.tokenVersion());
            return new Actor(user.id(), subject, tenantId, token);
        }
    }

    /** Tenant de plataforma (NEXSYS) con su administrador, creado una vez por contexto de prueba. */
    public Actor platformAdmin() {
        Actor current = platformAdmin;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (platformAdmin == null) {
                String code = "PLAT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
                UUID tenantId = tenantService.create(new CreateTenantRequest(
                        code, "Plataforma Nexsys", TenantType.NEXSYS, "COP", "America/Bogota")).id();
                platformAdmin = newActor(tenantId, "PLATFORM_ADMIN");
            }
            return platformAdmin;
        }
    }

    /** Emite un token a medida para pruebas de rechazo (sin tid, tv distinto, roles arbitrarios). */
    public String token(UUID tenantId, String subject, List<String> roles, int tokenVersion) {
        return issuer.issue(tenantId, subject, roles, tokenVersion);
    }
}
