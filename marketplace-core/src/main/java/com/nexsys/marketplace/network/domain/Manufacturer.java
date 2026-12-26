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
 * Fabricante (WF-05, 02 §4.2): referencia global de plataforma, sin tenant. Es el agregado raiz de los
 * programas, las autorizaciones a partners y las certificaciones.
 */
@Entity
@Table(name = "manufacturer")
public class Manufacturer {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9][A-Z0-9_-]{2,31}$");
    private static final Pattern COUNTRY_PATTERN = Pattern.compile("^[A-Z]{2}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(name = "legal_name", nullable = false, length = 200)
    private String legalName;

    @Column(name = "brand_name", length = 120)
    private String brandName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ManufacturerStatus status;

    @Column(nullable = false, length = 2)
    private String country;

    @Column(length = 200)
    private String website;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Manufacturer() {
        // Requerido por JPA.
    }

    private Manufacturer(UUID id, String code, String legalName, String brandName, String country, String website) {
        this.id = Objects.requireNonNull(id, "id");
        this.code = normalizeCode(code);
        this.legalName = requireText(legalName, 200, "La razon social es obligatoria");
        this.brandName = optionalText(brandName, 120);
        this.country = normalizeCountry(country);
        this.website = optionalText(website, 200);
        this.status = ManufacturerStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public static Manufacturer register(UUID id, String code, String legalName, String brandName, String country,
                                        String website) {
        return new Manufacturer(id, code, legalName, brandName, country, website);
    }

    public void deactivate() {
        this.status = ManufacturerStatus.INACTIVE;
    }

    public boolean isActive() {
        return status == ManufacturerStatus.ACTIVE;
    }

    private static String normalizeCode(String raw) {
        if (raw == null || !CODE_PATTERN.matcher(raw.trim().toUpperCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo del fabricante debe ser [A-Z0-9_-] de 3 a 32 caracteres");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeCountry(String raw) {
        if (raw == null || !COUNTRY_PATTERN.matcher(raw.trim().toUpperCase(Locale.ROOT)).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El pais debe ser un codigo ISO de dos letras");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String requireText(String raw, int max, String message) {
        if (raw == null || raw.isBlank() || raw.trim().length() > max) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, message);
        }
        return raw.trim();
    }

    private static String optionalText(String raw, int max) {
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

    public String getCode() {
        return code;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getBrandName() {
        return brandName;
    }

    public ManufacturerStatus getStatus() {
        return status;
    }

    public String getCountry() {
        return country;
    }

    public String getWebsite() {
        return website;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
