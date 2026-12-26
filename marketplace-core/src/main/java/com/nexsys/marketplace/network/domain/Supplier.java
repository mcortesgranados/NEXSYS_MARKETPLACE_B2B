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
import java.util.regex.Pattern;

/**
 * Proveedor del tenant (WF-06, 02 §4.2): producto o servicio que el marketplace compra (tipo
 * {@code MANUFACTURER}, {@code DISTRIBUTOR}, {@code LOGISTICS} o {@code SERVICE}). Un proveedor
 * {@code INACTIVE} no admite nuevas ordenes a proveedor ({@code 409 SUPPLIER_INACTIVE}) y su desactivacion
 * emite {@code SupplierDeactivated}.
 */
@Entity
@Table(name = "supplier")
public class Supplier {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{1,31}$");
    private static final Pattern COUNTRY_PATTERN = Pattern.compile("^[A-Z]{2}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 32)
    private String code;

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SupplierType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SupplierStatus status;

    @Column(length = 2)
    private String country;

    @Column(name = "tax_id", length = 32)
    private String taxId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "deactivated_at")
    private Instant deactivatedAt;

    @Version
    private long version;

    protected Supplier() {
        // Requerido por JPA.
    }

    private Supplier(UUID id, UUID tenantId, String code, String legalName, SupplierType type, String country,
                     String taxId) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        if (code == null || !CODE_PATTERN.matcher(code.trim().toUpperCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo del proveedor debe ser [A-Z0-9_-] de 2 a 32 caracteres");
        }
        this.code = code.trim().toUpperCase(Locale.ROOT);
        if (legalName == null || legalName.isBlank() || legalName.trim().length() > 200) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La razon social del proveedor es obligatoria");
        }
        this.legalName = legalName.trim();
        this.type = Objects.requireNonNull(type, "type");
        this.country = normalizeCountry(country);
        this.taxId = optional(taxId, 32);
        this.status = SupplierStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public static Supplier register(UUID id, UUID tenantId, String code, String legalName, SupplierType type,
                                    String country, String taxId) {
        return new Supplier(id, tenantId, code, legalName, type, country, taxId);
    }

    /** Desactiva el proveedor; hacerlo dos veces es {@code 409 ILLEGAL_STATE_TRANSITION}. */
    public void deactivate(Instant at) {
        if (status == SupplierStatus.INACTIVE) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El proveedor ya esta inactivo");
        }
        this.status = SupplierStatus.INACTIVE;
        this.deactivatedAt = at;
    }

    public boolean isActive() {
        return status == SupplierStatus.ACTIVE;
    }

    private static String normalizeCountry(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if (!COUNTRY_PATTERN.matcher(raw.trim().toUpperCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El pais debe ser un codigo ISO de dos letras");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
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

    public String getCode() {
        return code;
    }

    public String getLegalName() {
        return legalName;
    }

    public SupplierType getType() {
        return type;
    }

    public SupplierStatus getStatus() {
        return status;
    }

    public String getCountry() {
        return country;
    }

    public String getTaxId() {
        return taxId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDeactivatedAt() {
        return deactivatedAt;
    }
}
