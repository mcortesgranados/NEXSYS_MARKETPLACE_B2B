package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Bundle o kit de un producto (WF-10, 02 §4.4): agrupa SKUs de otros productos con su cantidad. Un bundle
 * no puede contener un SKU de su propio producto ({@code 422 BUNDLE_CYCLE}); los ciclos transitivos los
 * impide {@link BundleGraph} antes de llamar a {@link #addItem(UUID, UUID, int)}.
 */
@Entity
@Table(name = "bundle", uniqueConstraints = @UniqueConstraint(name = "uk_bundle_product_name",
        columnNames = {"tenant_id", "product_id", "name"}))
public class Bundle {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(nullable = false, length = 160)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BundleStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "bundle", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<BundleItem> items = new ArrayList<>();

    protected Bundle() {
        // Requerido por JPA.
    }

    private Bundle(UUID id, UUID tenantId, UUID productId, String name) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.productId = Objects.requireNonNull(productId, "productId");
        this.name = requireName(name);
        this.status = BundleStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public static Bundle create(UUID tenantId, UUID productId, String name) {
        return new Bundle(UUID.randomUUID(), tenantId, productId, name);
    }

    /** Agrega un SKU al bundle; si el SKU es del mismo producto es {@code 422 BUNDLE_CYCLE}. */
    public BundleItem addItem(UUID skuId, UUID skuProductId, int quantity) {
        Objects.requireNonNull(skuId, "skuId");
        Objects.requireNonNull(skuProductId, "skuProductId");
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad del bundle debe ser positiva");
        }
        if (skuProductId.equals(productId)) {
            throw new DomainException(ErrorCode.BUNDLE_CYCLE,
                    "Un bundle no puede contener un SKU de su propio producto");
        }
        boolean duplicated = items.stream().anyMatch(item -> item.getSkuId().equals(skuId));
        if (duplicated) {
            throw new DomainException(ErrorCode.CONFLICT, "El SKU ya esta en el bundle");
        }
        BundleItem item = new BundleItem(UUID.randomUUID(), this, skuId, quantity);
        items.add(item);
        return item;
    }

    private static String requireName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del bundle es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 160) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del bundle excede 160 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getName() {
        return name;
    }

    public BundleStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }

    public List<BundleItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
