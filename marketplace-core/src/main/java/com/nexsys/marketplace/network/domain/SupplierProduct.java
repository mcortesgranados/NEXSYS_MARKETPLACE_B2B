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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Producto de un proveedor con su costo (WF-06, 02 §4.2). {@code unitCost}, {@code supplierSku} y
 * {@code leadTimeDays} son informacion interna: la proyeccion publica del proveedor
 * ({@code SupplierPublicView}) no los expone.
 *
 * <p>TODO(WF-18): si {@code currency} difiere de la moneda del tenant, el costo necesita una tasa de
 * cambio registrada; esa validacion y la conversion llegan con el motor de moneda (WF-18). Hasta
 * entonces el costo se guarda en su moneda original y se compara tal cual.</p>
 */
@Entity
@Table(name = "supplier_product")
public class SupplierProduct {

    private static final int MAX_NAME = 200;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "supplier_id", nullable = false, updatable = false)
    private UUID supplierId;

    /** TODO(WF-10): FK compuesta a sku cuando E3 publique el catalogo. */
    @Column(name = "sku_id")
    private UUID skuId;

    @Column(name = "supplier_sku", nullable = false, length = 64)
    private String supplierSku;

    @Column(nullable = false, length = MAX_NAME)
    private String name;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitCost;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "lead_time_days", nullable = false)
    private int leadTimeDays;

    @Column(name = "minimum_quantity", nullable = false)
    private int minimumQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SupplierProductStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected SupplierProduct() {
        // Requerido por JPA.
    }

    private SupplierProduct(UUID id, UUID tenantId, UUID supplierId, UUID skuId, String supplierSku, String name,
                            BigDecimal unitCost, String currency, int leadTimeDays, int minimumQuantity) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.supplierId = Objects.requireNonNull(supplierId, "supplierId");
        this.skuId = skuId;
        if (supplierSku == null || supplierSku.isBlank() || supplierSku.trim().length() > 64) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El SKU del proveedor es obligatorio (hasta 64)");
        }
        this.supplierSku = supplierSku.trim();
        if (name == null || name.isBlank() || name.trim().length() > MAX_NAME) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El nombre del producto es obligatorio");
        }
        this.name = name.trim();
        if (unitCost == null || unitCost.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "unitCost debe ser mayor o igual que 0");
        }
        this.unitCost = unitCost;
        if (currency == null || !currency.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe ser un codigo ISO de tres letras");
        }
        this.currency = currency.trim().toUpperCase(Locale.ROOT);
        if (leadTimeDays < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "leadTimeDays no puede ser negativo");
        }
        this.leadTimeDays = leadTimeDays;
        if (minimumQuantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "minimumQuantity debe ser mayor que 0");
        }
        this.minimumQuantity = minimumQuantity;
        this.status = SupplierProductStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public static SupplierProduct create(UUID id, UUID tenantId, UUID supplierId, UUID skuId, String supplierSku,
                                         String name, BigDecimal unitCost, String currency, int leadTimeDays,
                                         int minimumQuantity) {
        return new SupplierProduct(id, tenantId, supplierId, skuId, supplierSku, name, unitCost, currency,
                leadTimeDays, minimumQuantity);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public String getSupplierSku() {
        return supplierSku;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public String getCurrency() {
        return currency;
    }

    public int getLeadTimeDays() {
        return leadTimeDays;
    }

    public int getMinimumQuantity() {
        return minimumQuantity;
    }

    public SupplierProductStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
