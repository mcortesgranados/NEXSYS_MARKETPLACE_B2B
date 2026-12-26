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
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Orden a proveedor (WF-06, 02 §4.2): la PO que Nexsys envia al proveedor, distinta de la orden de venta
 * del reseller. Solo se crea si el proveedor esta {@code ACTIVE}; si esta {@code INACTIVE} el servicio
 * responde {@code 409 SUPPLIER_INACTIVE}.
 */
@Entity
@Table(name = "supplier_purchase_order")
public class SupplierPurchaseOrder {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "supplier_id", nullable = false, updatable = false)
    private UUID supplierId;

    @Column(name = "order_id")
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SupplierPurchaseOrderStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal total;

    @Column(name = "requested_date")
    private LocalDate requestedDate;

    @Column(name = "external_ref", length = 64)
    private String externalRef;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Version
    private long version;

    protected SupplierPurchaseOrder() {
        // Requerido por JPA.
    }

    private SupplierPurchaseOrder(UUID id, UUID tenantId, UUID supplierId, UUID orderId, String currency,
                                  BigDecimal total, LocalDate requestedDate, String externalRef, UUID createdBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.supplierId = Objects.requireNonNull(supplierId, "supplierId");
        this.orderId = orderId;
        if (currency == null || !currency.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda debe ser un codigo ISO de tres letras");
        }
        this.currency = currency.trim().toUpperCase(Locale.ROOT);
        if (total == null || total.signum() < 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "total debe ser mayor o igual que 0");
        }
        this.total = total;
        this.requestedDate = requestedDate;
        this.externalRef = externalRef == null || externalRef.isBlank() ? null : externalRef.trim();
        this.status = SupplierPurchaseOrderStatus.DRAFT;
        this.createdAt = Instant.now();
        this.createdBy = createdBy;
    }

    public static SupplierPurchaseOrder create(UUID id, UUID tenantId, UUID supplierId, UUID orderId, String currency,
                                               BigDecimal total, LocalDate requestedDate, String externalRef,
                                               UUID createdBy) {
        return new SupplierPurchaseOrder(id, tenantId, supplierId, orderId, currency, total, requestedDate,
                externalRef, createdBy);
    }

    public void place() {
        if (status != SupplierPurchaseOrderStatus.DRAFT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo una orden a proveedor en DRAFT se puede enviar");
        }
        this.status = SupplierPurchaseOrderStatus.PLACED;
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

    public UUID getOrderId() {
        return orderId;
    }

    public SupplierPurchaseOrderStatus getStatus() {
        return status;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public LocalDate getRequestedDate() {
        return requestedDate;
    }

    public String getExternalRef() {
        return externalRef;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
