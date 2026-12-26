package com.nexsys.marketplace.network.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Direccion de un partner (WF-07): {@code FISCAL} o {@code SHIPPING}. Es inmutable una vez creada (no
 * tiene metodos de modificacion ni la API expone PUT/DELETE): una orden ya emitida no cambia hacia
 * atras. Para cambiar una direccion se crea otra.
 */
@Entity
@Table(name = "partner_address")
public class PartnerAddress {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private UUID partnerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AddressType type;

    @Column(nullable = false, length = 200)
    private String line1;

    @Column(nullable = false, length = 80)
    private String city;

    @Column(length = 80)
    private String region;

    @Column(nullable = false, length = 2)
    private String country;

    @Column(name = "postal_code", length = 16)
    private String postalCode;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PartnerAddress() {
        // Requerido por JPA.
    }

    private PartnerAddress(UUID id, UUID tenantId, UUID partnerId, AddressType type, String line1, String city,
                           String region, String country, String postalCode) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.partnerId = Objects.requireNonNull(partnerId, "partnerId");
        this.type = Objects.requireNonNull(type, "type");
        this.line1 = required(line1, 200, "line1");
        this.city = required(city, 80, "city");
        this.region = optional(region, 80);
        String normalizedCountry = required(country, 2, "country").toUpperCase(Locale.ROOT);
        if (!normalizedCountry.matches("^[A-Z]{2}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "country debe ser un codigo ISO de dos letras");
        }
        this.country = normalizedCountry;
        this.postalCode = optional(postalCode, 16);
        this.createdAt = Instant.now();
    }

    public static PartnerAddress add(UUID id, UUID tenantId, UUID partnerId, AddressType type, String line1,
                                     String city, String region, String country, String postalCode) {
        return new PartnerAddress(id, tenantId, partnerId, type, line1, city, region, country, postalCode);
    }

    private static String required(String raw, int max, String field) {
        if (raw == null || raw.isBlank() || raw.trim().length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, field + " es obligatorio (hasta " + max + ")");
        }
        return raw.trim();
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

    public UUID getPartnerId() {
        return partnerId;
    }

    public AddressType getType() {
        return type;
    }

    public String getLine1() {
        return line1;
    }

    public String getCity() {
        return city;
    }

    public String getRegion() {
        return region;
    }

    public String getCountry() {
        return country;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

