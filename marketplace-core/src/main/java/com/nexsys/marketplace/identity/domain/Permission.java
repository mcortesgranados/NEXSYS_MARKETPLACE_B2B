package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Permiso atomico con ambito de tenant (WF-12), con formato {@code recurso:accion}
 * ({@code quote:create}, {@code order:confirm}, {@code discount:approve}, {@code catalog:read}).
 * El catalogo de permisos conocidos se amplia en WF-13 ({@code PermissionCatalog}); aqui solo se
 * valida el formato y se persiste.
 */
@Entity
@Table(name = "permission")
public class Permission {

    private static final Pattern RESOURCE_PATTERN = Pattern.compile("^[a-z][a-z0-9_.-]{0,63}$");
    private static final Pattern ACTION_PATTERN = Pattern.compile("^[a-z][a-z0-9_.-]{0,31}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 96)
    private String code;

    @Column(nullable = false, length = 64)
    private String resource;

    @Column(nullable = false, length = 32)
    private String action;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Permission() {
        // Requerido por JPA.
    }

    private Permission(UUID id, UUID tenantId, String resource, String action) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.resource = resource;
        this.action = action;
        this.code = resource + ":" + action;
        this.createdAt = Instant.now();
    }

    public static Permission create(UUID id, UUID tenantId, String code) {
        String normalized = normalizeCode(code);
        String[] parts = normalized.split(":");
        return new Permission(id, tenantId, parts[0], parts[1]);
    }

    /** Normaliza y valida {@code recurso:accion}. */
    public static String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo de permiso es obligatorio");
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        String[] parts = value.split(":", -1);
        if (parts.length != 2
                || !RESOURCE_PATTERN.matcher(parts[0]).matches()
                || !ACTION_PATTERN.matcher(parts[1]).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El permiso debe tener la forma recurso:accion (minusculas, sin espacios)");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getCode() {
        return code;
    }

    public String getResource() {
        return resource;
    }

    public String getAction() {
        return action;
    }
}
