package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Autorizacion de un fabricante a un partner (WF-05, 02 §4.2): tipo, territorio y segmento con
 * vigencia. {@code *} en territorio o segmento actua como comodin. Solo una autorizacion {@code ACTIVE}
 * y vigente en la fecha ({@link #isEffectiveFor}) habilita la venta; revocarla deja de habilitar en la
 * siguiente evaluacion.
 */
@Entity
@Table(name = "manufacturer_authorization")
public class ManufacturerAuthorization {

    public static final String ANY = "*";

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "manufacturer_id", nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "authorization_type", nullable = false, length = 32)
    private AuthorizationType authorizationType;

    @Column(nullable = false, length = 16)
    private String territory;

    @Column(nullable = false, length = 32)
    private String segment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AuthorizationStatus status;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    @Column(name = "revoke_reason", length = 300)
    private String revokeReason;

    @Version
    private long version;

    protected ManufacturerAuthorization() {
        // Requerido por JPA.
    }

    private ManufacturerAuthorization(UUID id, UUID tenantId, UUID manufacturerId, UUID partnerId,
                                      AuthorizationType type, String territory, String segment,
                                      LocalDate validFrom, LocalDate validTo, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.authorizationType = Objects.requireNonNull(type, "authorizationType");
        this.territory = normalizeScope(territory, 16, "El territorio es obligatorio");
        this.segment = normalizeScope(segment, 32, "El segmento es obligatorio");
        this.validFrom = Objects.requireNonNull(validFrom, "validFrom");
        this.validTo = Objects.requireNonNull(validTo, "validTo");
        if (validTo.isBefore(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo no puede ser anterior a validFrom");
        }
        this.status = AuthorizationStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static ManufacturerAuthorization grant(UUID id, UUID tenantId, UUID manufacturerId, UUID partnerId,
                                                  AuthorizationType type, String territory, String segment,
                                                  LocalDate validFrom, LocalDate validTo, UUID createdBy) {
        return new ManufacturerAuthorization(id, tenantId, manufacturerId, partnerId, type, territory, segment,
                validFrom, validTo, createdBy);
    }

    /** Revoca la autorizacion; una autorizacion ya revocada no se revoca dos veces. */
    public void revoke(UUID actorId, String reason, Instant at) {
        if (status == AuthorizationStatus.REVOKED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "La autorizacion ya esta revocada");
        }
        this.status = AuthorizationStatus.REVOKED;
        this.revokedAt = at;
        this.revokedBy = actorId;
        this.revokeReason = reason == null || reason.isBlank() ? null : truncate(reason.trim(), 300);
    }

    /** {@code true} si esta ACTIVE, dentro de su vigencia y cubre territorio y segmento pedidos. */
    public boolean isEffectiveFor(LocalDate onDate, String requestedTerritory, String requestedSegment) {
        if (status != AuthorizationStatus.ACTIVE) {
            return false;
        }
        if (onDate.isBefore(validFrom) || onDate.isAfter(validTo)) {
            return false;
        }
        return covers(territory, requestedTerritory) && covers(segment, requestedSegment);
    }

    static boolean covers(String granted, String requested) {
        if (granted == null || requested == null || requested.isBlank()) {
            return false;
        }
        return ANY.equals(granted) || granted.equalsIgnoreCase(requested.trim());
    }

    private static String normalizeScope(String raw, int max, String message) {
        if (raw == null || raw.isBlank() || raw.trim().length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, message);
        }
        return raw.trim().toUpperCase(Locale.ROOT);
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

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public UUID getPartnerId() {
        return partnerId;
    }

    public AuthorizationType getAuthorizationType() {
        return authorizationType;
    }

    public String getTerritory() {
        return territory;
    }

    public String getSegment() {
        return segment;
    }

    public AuthorizationStatus getStatus() {
        return status;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public UUID getRevokedBy() {
        return revokedBy;
    }

    public String getRevokeReason() {
        return revokeReason;
    }
}
