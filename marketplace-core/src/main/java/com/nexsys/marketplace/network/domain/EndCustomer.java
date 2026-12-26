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
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Cliente final (WF-07): pertenece siempre a un partner reseller del mismo tenant (invariante: no se
 * comparte entre resellers, la FK compuesta y la RLS lo garantizan en la base y el servicio lo valida
 * en el dominio).
 */
@Entity
@Table(name = "end_customer")
public class EndCustomer {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "reseller_id", nullable = false, updatable = false)
    private UUID resellerId;

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName;

    @Column(name = "tax_id", length = 32)
    private String taxId;

    @Column(length = 32)
    private String segment;

    @Column(length = 2)
    private String country;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EndCustomerStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected EndCustomer() {
        // Requerido por JPA.
    }

    private EndCustomer(UUID id, UUID tenantId, UUID resellerId, String legalName, String taxId, String segment,
                        String country) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.resellerId = Objects.requireNonNull(resellerId, "resellerId");
        if (legalName == null || legalName.isBlank() || legalName.trim().length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La razon social del cliente final es obligatoria");
        }
        this.legalName = legalName.trim();
        this.taxId = optional(taxId, 32);
        this.segment = optional(segment, 32);
        if (country != null && !country.isBlank()) {
            String normalized = country.trim().toUpperCase(Locale.ROOT);
            if (!normalized.matches("^[A-Z]{2}$")) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "country debe ser un codigo ISO de dos letras");
            }
            this.country = normalized;
        }
        this.status = EndCustomerStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public static EndCustomer register(UUID id, UUID tenantId, UUID resellerId, String legalName, String taxId,
                                       String segment, String country) {
        return new EndCustomer(id, tenantId, resellerId, legalName, taxId, segment, country);
    }

    public void deactivate() {
        this.status = EndCustomerStatus.INACTIVE;
    }

    private static String optional(String raw, int max) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El texto supera " + max + " caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getResellerId() {
        return resellerId;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getTaxId() {
        return taxId;
    }

    public String getSegment() {
        return segment;
    }

    public String getCountry() {
        return country;
    }

    public EndCustomerStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

