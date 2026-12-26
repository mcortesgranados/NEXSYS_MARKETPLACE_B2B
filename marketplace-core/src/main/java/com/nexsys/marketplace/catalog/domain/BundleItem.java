package com.nexsys.marketplace.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Linea de un {@link Bundle}: un SKU con su cantidad (WF-10). */
@Entity
@Table(name = "bundle_item", uniqueConstraints = @UniqueConstraint(name = "uk_bundle_item",
        columnNames = {"tenant_id", "bundle_id", "sku_id"}))
public class BundleItem {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bundle_id", nullable = false, updatable = false)
    private Bundle bundle;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BundleItem() {
        // Requerido por JPA.
    }

    BundleItem(UUID id, Bundle bundle, UUID skuId, int quantity) {
        this.id = Objects.requireNonNull(id, "id");
        this.bundle = Objects.requireNonNull(bundle, "bundle");
        this.tenantId = bundle.getTenantId();
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.quantity = quantity;
        this.createdAt = Instant.now();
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

    public int getQuantity() {
        return quantity;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
