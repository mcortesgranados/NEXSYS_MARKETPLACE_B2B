package com.nexsys.marketplace.logistics.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.Objects;
import java.util.UUID;

/**
 * Linea de envio: una cantidad de una linea de orden. Si el producto es serializado, la linea lleva
 * exactamente un serial (una fila por serial); una linea sin serial es una linea "a granel" que se
 * rechaza al despachar con {@code 409 SERIAL_NOT_ASSIGNED}.
 */
@Entity
@Table(name = "shipment_line")
public class ShipmentLine {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false, updatable = false)
    private Shipment shipment;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Column(name = "serial_id", updatable = false)
    private UUID serialId;

    protected ShipmentLine() {
        // Requerido por JPA.
    }

    private ShipmentLine(Shipment shipment, int lineNo, UUID orderLineId, int quantity, UUID serialId) {
        this.id = UUID.randomUUID();
        this.shipment = shipment;
        this.tenantId = shipment.getTenantId();
        this.lineNo = lineNo;
        this.orderLineId = Objects.requireNonNull(orderLineId, "orderLineId");
        this.quantity = quantity;
        this.serialId = serialId;
    }

    static ShipmentLine of(Shipment shipment, int lineNo, UUID orderLineId, int quantity, UUID serialId) {
        return new ShipmentLine(shipment, lineNo, orderLineId, quantity, serialId);
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public int getQuantity() {
        return quantity;
    }

    public UUID getSerialId() {
        return serialId;
    }
}
