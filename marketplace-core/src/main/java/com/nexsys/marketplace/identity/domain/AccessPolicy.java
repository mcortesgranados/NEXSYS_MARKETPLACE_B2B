package com.nexsys.marketplace.identity.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Politica de acceso propia del tenant (WF-13): regla declarativa que se suma a la matriz base del
 * {@link PermissionCatalog}. {@code subject} es {@code *}, {@code role:CODE}, {@code user:<uuid>} o
 * {@code sub:<idp_subject>}; {@code conditionJson} es el arbol de {@link PolicyCondition} en JSON
 * (vacio = sin condicion); {@code effect} es {@code ALLOW} o {@code DENY} y {@code DENY} prevalece.
 *
 * <p>La condicion se guarda como JSON y se interpreta en la capa de aplicacion
 * ({@code ConditionCodec}); el dominio no conoce Jackson.</p>
 */
@Entity
@Table(name = "access_policy")
public class AccessPolicy {

    public static final String ANY_SUBJECT = "*";
    public static final int MIN_PRIORITY = 0;
    public static final int MAX_PRIORITY = 1000;
    public static final int DEFAULT_PRIORITY = 100;

    private static final Pattern RESOURCE_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,63}$");
    private static final Pattern ACTION_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");
    private static final int MAX_DESCRIPTION = 400;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 120)
    private String subject;

    @Column(nullable = false, length = 64)
    private String resource;

    @Column(nullable = false, length = 32)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "condition_json")
    private String conditionJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private PolicyEffect effect;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "valid_from")
    private Instant validFrom;

    @Column(name = "valid_to")
    private Instant validTo;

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

    protected AccessPolicy() {
        // Requerido por JPA.
    }

    private AccessPolicy(UUID id, UUID tenantId, String subject, String resource, String action,
                         String conditionJson, PolicyEffect effect, int priority, String description,
                         Instant validFrom, Instant validTo, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.subject = normalizeSubject(subject);
        this.resource = normalizeResource(resource);
        this.action = normalizeAction(action);
        this.conditionJson = conditionJson == null || conditionJson.isBlank() ? null : conditionJson.trim();
        this.effect = Objects.requireNonNull(effect, "effect");
        this.priority = validatePriority(priority);
        if (validFrom != null && validTo != null && !validTo.isAfter(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo debe ser posterior a validFrom");
        }
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.description = description == null || description.isBlank() ? null : truncate(description.trim());
        this.enabled = true;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static AccessPolicy define(UUID id, UUID tenantId, String subject, String resource, String action,
                                      String conditionJson, PolicyEffect effect, Integer priority, String description,
                                      Instant validFrom, Instant validTo, UUID createdBy) {
        return new AccessPolicy(id, tenantId, subject, resource, action, conditionJson, effect,
                priority == null ? DEFAULT_PRIORITY : priority, description, validFrom, validTo, createdBy);
    }

    /** Desactiva la politica sin borrarla (la auditoria conserva la fila). */
    public void disable(UUID actorId) {
        if (enabled) {
            this.enabled = false;
            this.updatedAt = Instant.now();
            this.updatedBy = actorId;
        }
    }

    /** {@code true} si la politica esta habilitada y vigente en el instante dado. */
    public boolean isEffectiveAt(Instant at) {
        if (!enabled) {
            return false;
        }
        if (validFrom != null && at.isBefore(validFrom)) {
            return false;
        }
        return validTo == null || at.isBefore(validTo);
    }

    /** Candidata evaluable equivalente a esta fila. */
    public PolicyCandidate toCandidate(PolicyCondition condition) {
        return new PolicyCandidate(id.toString(), subject, effect, condition, priority);
    }

    static String normalizeSubject(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El sujeto de la politica es obligatorio");
        }
        String value = raw.trim();
        if (ANY_SUBJECT.equals(value)) {
            return value;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith("role:")) {
            return "role:" + Role.normalizeCode(value.substring("role:".length()));
        }
        if (lower.startsWith("user:")) {
            String id = value.substring("user:".length()).trim();
            try {
                return "user:" + UUID.fromString(id);
            } catch (IllegalArgumentException malformed) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "El sujeto user: debe llevar un UUID valido");
            }
        }
        if (lower.startsWith("sub:")) {
            String subject = value.substring("sub:".length()).trim();
            if (subject.isEmpty() || subject.length() > 112) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "El sujeto sub: debe tener 1 a 112 caracteres");
            }
            return "sub:" + subject;
        }
        throw new DomainException(ErrorCode.VALIDATION_FAILED,
                "El sujeto de la politica debe ser *, role:CODIGO, user:<uuid> o sub:<idp_subject>");
    }

    static String normalizeResource(String raw) {
        if (raw == null || !RESOURCE_PATTERN.matcher(raw.trim().toLowerCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El recurso de la politica debe ser minusculas [a-z0-9-] de 2 a 64 caracteres");
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    static String normalizeAction(String raw) {
        if (raw == null || !ACTION_PATTERN.matcher(raw.trim().toLowerCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La accion de la politica debe ser minusculas [a-z0-9-] de 2 a 32 caracteres");
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static int validatePriority(int value) {
        if (value < MIN_PRIORITY || value > MAX_PRIORITY) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La prioridad de la politica debe estar entre 0 y 1000");
        }
        return value;
    }

    private static String truncate(String value) {
        return value.length() <= MAX_DESCRIPTION ? value : value.substring(0, MAX_DESCRIPTION);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getSubject() {
        return subject;
    }

    public String getResource() {
        return resource;
    }

    public String getAction() {
        return action;
    }

    public String getConditionJson() {
        return conditionJson;
    }

    public PolicyEffect getEffect() {
        return effect;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
