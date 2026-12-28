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
 * Cumplimiento de una linea de la orden: de donde sale el producto (stock, envio directo del
 * proveedor o aprovisionamiento). Lo crea {@link SalesOrder#allocate(UUID, String)}; WF-28 lo completa
 * con ordenes de compra y envios.
 */
@Entity
@Table(name = "order_fulfillment")
public class OrderFulfillment {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private SalesOrder salesOrder;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_line_id", updatable = false)
    private UUID orderLineId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private FulfillmentType type;

    @Column(name = "supplier_id")
    private UUID supplierId;

    @Column(name = "inventory_node_id")
    private UUID inventoryNodeId;

    @Column(name = "shipment_id")
    private UUID shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private FulfillmentStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OrderFulfillment() {
        // Requerido por JPA.
    }

    private OrderFulfillment(SalesOrder order, UUID orderLineId, FulfillmentType type) {
        this.id = UUID.randomUUID();
        this.salesOrder = order;
        this.tenantId = order.getTenantId();
        this.orderLineId = Objects.requireNonNull(orderLineId, "orderLineId");
        this.type = Objects.requireNonNull(type, "type");
        this.status = FulfillmentStatus.PENDING;
        this.createdAt = Instant.now();
    }

    static OrderFulfillment pending(SalesOrder order, UUID orderLineId, FulfillmentType type) {
        return new OrderFulfillment(order, orderLineId, type);
    }

    /** Marca el cumplimiento como entregado; idempotente para reintentos de consumidores. */
    void markDelivered() {
        if (status == FulfillmentStatus.CANCELLED) {
            return;
        }
        this.status = FulfillmentStatus.DELIVERED;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public FulfillmentType getType() {
        return type;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getInventoryNodeId() {
        return inventoryNodeId;
    }

    public UUID getShipmentId() {
        return shipmentId;
    }

    public FulfillmentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
