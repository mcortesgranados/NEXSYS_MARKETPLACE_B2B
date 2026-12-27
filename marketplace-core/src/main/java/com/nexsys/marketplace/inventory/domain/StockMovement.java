package com.nexsys.marketplace.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Movimiento del libro de stock (WF-19): todo cambio de {@code stock_item} deja exactamente un
 * movimiento. {@code quantity} es el delta sobre {@code on_hand} (IN/RETURN &gt; 0, OUT &lt; 0, ADJUST con
 * signo, RESERVE/RELEASE 0); {@code sum(quantity) == on_hand}.
 */
@Entity
@Table(name = "stock_movement")
public class StockMovement {

    public enum MovementType {
        IN,
        OUT,
        RESERVE,
        RELEASE,
        ADJUST,
        RETURN
    }

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "stock_item_id", nullable = false, updatable = false)
    private UUID stockItemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 16)
    private MovementType movementType;

    @Column(nullable = false)
    private int quantity;

    @Column(length = 200)
    private String reason;

    @Column(name = "reference_type", length = 32)
    private String referenceType;

    @Column(name = "reference_id")
    private UUID referenceId;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected StockMovement() {
    }

    public static StockMovement of(UUID tenantId, UUID stockItemId, MovementType type, int quantity, String reason,
                                   String referenceType, UUID referenceId, UUID actorId, Instant now) {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(stockItemId, "stockItemId");
        Objects.requireNonNull(type, "type");
        StockMovement movement = new StockMovement();
        movement.id = UUID.randomUUID();
        movement.tenantId = tenantId;
        movement.stockItemId = stockItemId;
        movement.movementType = type;
        movement.quantity = quantity;
        movement.reason = reason;
        movement.referenceType = referenceType;
        movement.referenceId = referenceId;
        movement.actorId = actorId;
        movement.createdAt = now;
        return movement;
    }

    public UUID getId() {
        return id;
    }

    public UUID getStockItemId() {
        return stockItemId;
    }

    public MovementType getMovementType() {
        return movementType;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getReason() {
        return reason;
    }
}
