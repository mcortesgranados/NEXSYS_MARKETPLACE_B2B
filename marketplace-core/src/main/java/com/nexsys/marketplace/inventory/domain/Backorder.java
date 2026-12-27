package com.nexsys.marketplace.inventory.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Backorder de una linea sin ATP (WF-21): OPEN -> RESOLVED | CANCELLED. Solo si el SKU lo admite. */
@Entity
@Table(name = "backorder")
public class Backorder {

    public enum Status {
        OPEN,
        RESOLVED,
        CANCELLED
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(length = 200)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected Backorder() {
    }

    public static Backorder open(UUID tenantId, UUID orderId, UUID orderLineId, UUID skuId, int quantity, String reason,
                                 Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(orderLineId, "orderLineId");
        Objects.requireNonNull(skuId, "skuId");
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad del backorder debe ser positiva");
        }
        Backorder backorder = new Backorder();
        backorder.id = UUID.randomUUID();
        backorder.tenantId = tenantId;
        backorder.orderId = orderId;
        backorder.orderLineId = orderLineId;
        backorder.skuId = skuId;
        backorder.quantity = quantity;
        backorder.reason = reason;
        backorder.status = Status.OPEN;
        backorder.createdAt = now;
        return backorder;
    }

    public void resolve(Instant now) {
        if (status != Status.OPEN) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION, "El backorder ya no esta OPEN");
        }
        this.status = Status.RESOLVED;
        this.resolvedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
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

    public Status getStatus() {
        return status;
    }
}
