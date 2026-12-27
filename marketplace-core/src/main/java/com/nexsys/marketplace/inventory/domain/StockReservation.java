package com.nexsys.marketplace.inventory.domain;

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
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Reserva de stock de una linea de orden (WF-20): nace {@code HELD} con vencimiento (30 minutos por
 * defecto); {@code confirm} pasa a {@code CONFIRMED} (mueve reserved -> allocated); {@code release} a
 * {@code RELEASED}; el barrido de WF-21 vence las {@code HELD} caducadas ({@code EXPIRED}). Una reserva
 * ya cerrada es idempotente en {@code release}; confirmar una cerrada es {@code 409 ILLEGAL_STATE_TRANSITION}.
 */
@Entity
@Table(name = "stock_reservation")
public class StockReservation {

    public enum Status {
        HELD,
        CONFIRMED,
        RELEASED,
        EXPIRED
    }

    public static final long DEFAULT_HOLD_MINUTES = 30;

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", updatable = false)
    private UUID orderId;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "node_id", nullable = false, updatable = false)
    private UUID nodeId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Version
    private long version;

    protected StockReservation() {
    }

    public static StockReservation held(UUID tenantId, UUID orderId, UUID orderLineId, UUID skuId, UUID nodeId,
                                        int quantity, Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(orderLineId, "orderLineId");
        Objects.requireNonNull(skuId, "skuId");
        Objects.requireNonNull(nodeId, "nodeId");
        if (quantity <= 0) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La cantidad de la reserva debe ser positiva");
        }
        StockReservation reservation = new StockReservation();
        reservation.id = UUID.randomUUID();
        reservation.tenantId = tenantId;
        reservation.orderId = orderId;
        reservation.orderLineId = orderLineId;
        reservation.skuId = skuId;
        reservation.nodeId = nodeId;
        reservation.quantity = quantity;
        reservation.status = Status.HELD;
        reservation.createdAt = now;
        reservation.expiresAt = now.plus(DEFAULT_HOLD_MINUTES, ChronoUnit.MINUTES);
        return reservation;
    }

    public void confirm() {
        if (status == Status.CONFIRMED) {
            return;
        }
        if (status != Status.HELD) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo se confirma una reserva HELD (actual " + status + ")");
        }
        this.status = Status.CONFIRMED;
    }

    /** {@code true} si la reserva estaba HELD o CONFIRMED y se libero; {@code false} si ya estaba cerrada. */
    public boolean release() {
        if (status == Status.HELD || status == Status.CONFIRMED) {
            this.status = Status.RELEASED;
            return true;
        }
        return false;
    }

    /** Vence una reserva HELD caducada; {@code false} si ya no esta HELD. */
    public boolean expire(Instant now) {
        if (status != Status.HELD || expiresAt == null || expiresAt.isAfter(now)) {
            return false;
        }
        this.status = Status.EXPIRED;
        return true;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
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

    public UUID getNodeId() {
        return nodeId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
