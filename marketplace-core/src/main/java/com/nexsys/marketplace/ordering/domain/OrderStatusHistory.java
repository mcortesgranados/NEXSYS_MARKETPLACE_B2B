package com.nexsys.marketplace.ordering.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Fila del historial de estados de una orden: una por transicion, con origen, destino, motivo, actor
 * y momento. Es append-only por convencion del agregado: no tiene setters ni se modifica despues.
 */
@Entity
@Table(name = "order_status_history")
public class OrderStatusHistory {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private SalesOrder salesOrder;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 32, updatable = false)
    private SalesOrderStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 32, updatable = false)
    private SalesOrderStatus toStatus;

    @Column(length = 500, updatable = false)
    private String reason;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected OrderStatusHistory() {
        // Requerido por JPA.
    }

    private OrderStatusHistory(SalesOrder order, SalesOrderStatus fromStatus, SalesOrderStatus toStatus,
                               String reason, UUID actorId, Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.salesOrder = order;
        this.tenantId = order.getTenantId();
        this.fromStatus = fromStatus;
        this.toStatus = Objects.requireNonNull(toStatus, "toStatus");
        this.reason = reason;
        this.actorId = Objects.requireNonNull(actorId, "actorId");
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt");
    }

    static OrderStatusHistory record(SalesOrder order, SalesOrderStatus fromStatus, SalesOrderStatus toStatus,
                                     String reason, UUID actorId, Instant occurredAt) {
        return new OrderStatusHistory(order, fromStatus, toStatus, reason, actorId, occurredAt);
    }

    public UUID getId() {
        return id;
    }

    public SalesOrderStatus getFromStatus() {
        return fromStatus;
    }

    public SalesOrderStatus getToStatus() {
        return toStatus;
    }

    public String getReason() {
        return reason;
    }

    public UUID getActorId() {
        return actorId;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
