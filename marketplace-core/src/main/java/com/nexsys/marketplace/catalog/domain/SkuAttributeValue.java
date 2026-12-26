package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Valor de un atributo de catalogo para un SKU (WF-10): {@code value} tal como se capturo y
 * {@code normalizedValue} segun {@link AttributeValueNormalizer}, que es lo que indexa el trigram GIN y
 * filtrara WF-11. Un SKU tiene un solo valor por atributo.
 */
@Entity
@Table(name = "sku_attribute_value", uniqueConstraints = @UniqueConstraint(name = "uk_sku_attribute_value",
        columnNames = {"tenant_id", "sku_id", "attribute_id"}))
public class SkuAttributeValue {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "attribute_id", nullable = false, updatable = false)
    private UUID attributeId;

    /** Valor tal como se capturo; la columna se llama {@code raw_value} porque {@code value} es reservada en H2. */
    @Column(name = "raw_value", nullable = false, length = 200)
    private String rawValue;

    @Column(name = "normalized_value", nullable = false, length = 200)
    private String normalizedValue;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SkuAttributeValue() {
        // Requerido por JPA.
    }

    private SkuAttributeValue(UUID id, UUID tenantId, UUID skuId, UUID attributeId, String value,
                              String normalizedValue) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.attributeId = Objects.requireNonNull(attributeId, "attributeId");
        this.rawValue = requireValue(value);
        this.normalizedValue = requireValue(normalizedValue);
        this.createdAt = Instant.now();
    }

    public static SkuAttributeValue create(UUID tenantId, UUID skuId, UUID attributeId, String value,
                                          String normalizedValue) {
        return new SkuAttributeValue(UUID.randomUUID(), tenantId, skuId, attributeId, value, normalizedValue);
    }

    private static String requireValue(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El valor del atributo es obligatorio");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > AttributeValueNormalizer.MAX_LENGTH) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED,
                    "El valor del atributo excede " + AttributeValueNormalizer.MAX_LENGTH + " caracteres");
        }
        return trimmed;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public UUID getAttributeId() {
        return attributeId;
    }

    public String getValue() {
        return rawValue;
    }

    public String getNormalizedValue() {
        return normalizedValue;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
