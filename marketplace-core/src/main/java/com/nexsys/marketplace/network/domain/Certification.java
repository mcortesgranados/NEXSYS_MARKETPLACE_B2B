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
 * Certificacion de un partner en un fabricante (WF-05, 02 §4.2). Una certificacion {@code ACTIVE} pero
 * vencida (fecha posterior a {@code validTo}) no habilita la venta que la exige: {@link #isValidAt}.
 */
@Entity
@Table(name = "certification")
public class Certification {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "manufacturer_id", nullable = false, updatable = false)
    private UUID manufacturerId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Column(nullable = false, length = 64)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CertificationStatus status;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Version
    private long version;

    protected Certification() {
        // Requerido por JPA.
    }

    private Certification(UUID id, UUID tenantId, UUID manufacturerId, UUID partnerId, String code,
                          LocalDate validFrom, LocalDate validTo, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.manufacturerId = Objects.requireNonNull(manufacturerId, "manufacturerId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        if (code == null || code.isBlank() || code.trim().length() > 64) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo de la certificacion es obligatorio");
        }
        this.code = code.trim().toUpperCase(Locale.ROOT);
        this.validFrom = Objects.requireNonNull(validFrom, "validFrom");
        this.validTo = Objects.requireNonNull(validTo, "validTo");
        if (validTo.isBefore(validFrom)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo no puede ser anterior a validFrom");
        }
        this.status = CertificationStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static Certification register(UUID id, UUID tenantId, UUID manufacturerId, UUID partnerId, String code,
                                         LocalDate validFrom, LocalDate validTo, UUID createdBy) {
        return new Certification(id, tenantId, manufacturerId, partnerId, code, validFrom, validTo, createdBy);
    }

    public void revoke() {
        this.status = CertificationStatus.REVOKED;
    }

    /** {@code true} si esta ACTIVE y la fecha cae dentro de la vigencia. */
    public boolean isValidAt(LocalDate onDate) {
        return status == CertificationStatus.ACTIVE && !onDate.isBefore(validFrom) && !onDate.isAfter(validTo);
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

    public String getCode() {
        return code;
    }

    public CertificationStatus getStatus() {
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
}
