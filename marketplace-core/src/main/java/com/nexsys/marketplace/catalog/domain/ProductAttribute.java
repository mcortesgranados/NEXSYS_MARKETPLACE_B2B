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
import java.util.regex.Pattern;

/**
 * Definicion de un atributo de catalogo (WF-09): {@code code} estable (minusculas, {@code ram_gb}),
 * nombre visible, tipo, unidad opcional y si es filtrable en la busqueda. Las definiciones cuelgan del
 * catalogo (no del producto) para que varios productos compartan el mismo atributo; los valores por SKU
 * llegan en WF-10 ({@code sku_attribute_value.attribute_id}) y la busqueda por atributo en WF-11.
 */
@Entity
@Table(name = "product_attribute")
public class ProductAttribute {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,63}$");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "catalog_id", nullable = false, updatable = false)
    private UUID catalogId;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AttributeType type;

    @Column(length = 32)
    private String unit;

    @Column(nullable = false)
    private boolean filterable;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected ProductAttribute() {
        // Requerido por JPA.
    }

    private ProductAttribute(UUID id, UUID tenantId, UUID catalogId, String code, String name, AttributeType type,
                             String unit, boolean filterable) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.catalogId = Objects.requireNonNull(catalogId, "catalogId");
        this.code = normalizeCode(code);
        this.name = requireName(name);
        this.type = Objects.requireNonNull(type, "type");
        this.unit = normalizeUnit(unit);
        this.filterable = filterable;
        this.createdAt = Instant.now();
    }

    public static ProductAttribute define(UUID tenantId, UUID catalogId, String code, String name, AttributeType type,
                                          String unit, boolean filterable) {
        return new ProductAttribute(UUID.randomUUID(), tenantId, catalogId, code, name, type, unit, filterable);
    }

    private static String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El codigo del atributo es obligatorio");
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El codigo del atributo debe empezar por letra y tener 2 a 64 caracteres: letras, numeros o guion bajo");
        }
        return value;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del atributo es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del atributo excede 160 caracteres");
        }
        return value;
    }

    private static String normalizeUnit(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 32) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La unidad del atributo excede 32 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getCatalogId() {
        return catalogId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public AttributeType getType() {
        return type;
    }

    public String getUnit() {
        return unit;
    }

    public boolean isFilterable() {
        return filterable;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
