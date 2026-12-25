package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Rol RBAC con ambito de tenant (WF-12). El codigo es unico por tenant y se normaliza a mayusculas
 * ({@code ADMIN}, {@code SALES}, {@code APPROVER}, {@code PLATFORM_ADMIN}). Los permisos del rol viven
 * en {@code role_permission} y se resuelven por {@code MembershipRepository}.
 */
@Entity
@Table(name = "role")
public class Role {

    public static final String ADMIN = "ADMIN";
    public static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    public static final String SALES = "SALES";
    public static final String APPROVER = "APPROVER";

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,63}$");
    private static final int MAX_NAME = 120;
    private static final int MAX_DESCRIPTION = 400;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = MAX_NAME)
    private String name;

    @Column(length = MAX_DESCRIPTION)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected Role() {
        // Requerido por JPA.
    }

    private Role(UUID id, UUID tenantId, String code, String name, String description, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.code = normalizeCode(code);
        this.name = name == null || name.isBlank() ? this.code : truncate(name.trim(), MAX_NAME);
        this.description = description == null || description.isBlank() ? null : truncate(description.trim(), MAX_DESCRIPTION);
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static Role create(UUID id, UUID tenantId, String code, String name, String description, UUID createdBy) {
        return new Role(id, tenantId, code, name, description, createdBy);
    }

    /** Normaliza y valida un codigo de rol (mayusculas, letras/numeros/guion bajo, 2–64). */
    public static String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo de rol es obligatorio");
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo de rol debe empezar por letra y tener 2 a 64 caracteres [A-Z0-9_]");
        }
        return value;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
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

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }
}
