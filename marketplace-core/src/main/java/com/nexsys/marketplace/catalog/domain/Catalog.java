package com.nexsys.marketplace.catalog.domain;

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
 * Catalogo de un tenant (WF-09, 02 §4.4): agrupa categorias, atributos y productos con su moneda y su
 * locale por defecto. El nombre es unico por tenant y la moneda es un ISO 4217 de tres letras.
 */
@Entity
@Table(name = "catalog")
public class Catalog {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CatalogStatus status;

    @Column(name = "default_currency", nullable = false, length = 3)
    private String defaultCurrency;

    @Column(name = "default_locale", nullable = false, length = 16)
    private String defaultLocale;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected Catalog() {
        // Requerido por JPA.
    }

    private Catalog(UUID id, UUID tenantId, String name, String defaultCurrency, String defaultLocale) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.name = requireName(name);
        this.defaultCurrency = requireCurrency(defaultCurrency);
        this.defaultLocale = defaultLocale == null || defaultLocale.isBlank() ? "es-CO" : requireLocale(defaultLocale);
        this.status = CatalogStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    /** Alta del catalogo en {@code ACTIVE} (evento {@code CatalogCreated}). */
    public static Catalog create(UUID tenantId, String name, String defaultCurrency, String defaultLocale) {
        return new Catalog(UUID.randomUUID(), tenantId, name, defaultCurrency, defaultLocale);
    }

    public static Catalog create(UUID tenantId, String name, String defaultCurrency) {
        return new Catalog(UUID.randomUUID(), tenantId, name, defaultCurrency, null);
    }

    /** {@code true} si el catalogo admite escrituras (categorias, atributos, productos). */
    public boolean isActive() {
        return status == CatalogStatus.ACTIVE;
    }

    static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del catalogo es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del catalogo excede 160 caracteres");
        }
        return value;
    }

    private static String requireCurrency(String raw) {
        if (raw == null || !raw.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "La moneda por defecto debe ser un codigo ISO 4217 de tres letras");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String requireLocale(String raw) {
        String value = raw.trim();
        if (!value.matches("^[a-z]{2}(-[A-Z]{2})?$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El locale debe tener la forma es o es-CO");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public CatalogStatus getStatus() {
        return status;
    }

    public String getDefaultCurrency() {
        return defaultCurrency;
    }

    public String getDefaultLocale() {
        return defaultLocale;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
