package com.nexsys.marketplace.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/** Linea de una orden de compra (WF-28): SKU, cantidad y costo unitario opcional. */
@Entity
@Table(name = "purchase_order_line")
public class PurchaseOrderLine {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_line_id", updatable = false)
    private UUID orderLineId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "unit_cost", precision = 19, scale = 4, updatable = false)
    private BigDecimal unitCost;

    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal total;

    protected PurchaseOrderLine() {
        // Requerido por JPA.
    }

    private PurchaseOrderLine(UUID orderLineId, UUID skuId, int quantity, BigDecimal unitCost) {
        this.id = UUID.randomUUID();
        this.orderLineId = orderLineId;
        this.skuId = skuId;
        this.quantity = quantity;
        this.unitCost = unitCost == null ? null : unitCost.setScale(4, RoundingMode.HALF_UP);
        this.total = this.unitCost == null ? BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP)
                : this.unitCost.multiply(BigDecimal.valueOf(quantity)).setScale(4, RoundingMode.HALF_UP);
    }

    public static PurchaseOrderLine create(UUID orderLineId, UUID skuId, int quantity, BigDecimal unitCost) {
        return new PurchaseOrderLine(orderLineId, skuId, quantity, unitCost);
    }

    void attachTo(PurchaseOrder order) {
        this.purchaseOrder = order;
        this.tenantId = order.getTenantId();
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
