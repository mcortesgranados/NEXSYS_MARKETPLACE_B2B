package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Equivalencia entre dos SKU (WF-10): alternativa, mejora o accesorio. Un SKU no es equivalente de si mismo. */
@Entity
@Table(name = "product_equivalence", uniqueConstraints = @UniqueConstraint(name = "uk_product_equivalence",
        columnNames = {"tenant_id", "sku_id", "equivalent_sku_id", "type"}))
public class ProductEquivalence {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "equivalent_sku_id", nullable = false, updatable = false)
    private UUID equivalentSkuId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EquivalenceType type;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ProductEquivalence() {
        // Requerido por JPA.
    }

    private ProductEquivalence(UUID id, UUID tenantId, UUID skuId, UUID equivalentSkuId, EquivalenceType type) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.equivalentSkuId = Objects.requireNonNull(equivalentSkuId, "equivalentSkuId");
        this.type = Objects.requireNonNull(type, "type");
        if (skuId.equals(equivalentSkuId)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Un SKU no puede ser equivalente de si mismo");
        }
        this.createdAt = Instant.now();
    }

    public static ProductEquivalence create(UUID tenantId, UUID skuId, UUID equivalentSkuId, EquivalenceType type) {
        return new ProductEquivalence(UUID.randomUUID(), tenantId, skuId, equivalentSkuId, type);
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

    public UUID getEquivalentSkuId() {
        return equivalentSkuId;
    }

    public EquivalenceType getType() {
        return type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
