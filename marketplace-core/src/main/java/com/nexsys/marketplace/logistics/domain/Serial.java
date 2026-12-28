package com.nexsys.marketplace.logistics.domain;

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
import java.util.Objects;
import java.util.UUID;

/**
 * Serial: la unidad trazable de un SKU. {@code activeShipmentId} apunta al envio activo y tiene indice
 * unico parcial en la base (V17): un serial no puede viajar en dos envios activos a la vez. Se limpia al
 * entregar, cancelar o devolver.
 */
@Entity
@Table(name = "serial")
public class Serial {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "sku_id", nullable = false, updatable = false)
    private UUID skuId;

    @Column(name = "serial_number", nullable = false, length = 120, updatable = false)
    private String serialNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SerialStatus status;

    @Column(name = "warehouse_id")
    private UUID warehouseId;

    @Column(name = "warranty_start")
    private java.time.LocalDate warrantyStart;

    @Column(name = "warranty_end")
    private java.time.LocalDate warrantyEnd;

    @Column(name = "active_shipment_id")
    private UUID activeShipmentId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private long version;

    protected Serial() {
        // Requerido por JPA.
    }

    private Serial(UUID tenantId, UUID skuId, String serialNumber, UUID warehouseId, Instant now) {
        this.id = UUID.randomUUID();
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.skuId = Objects.requireNonNull(skuId, "skuId");
        this.serialNumber = requireSerialNumber(serialNumber);
        this.status = SerialStatus.IN_STOCK;
        this.warehouseId = warehouseId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static Serial inStock(UUID tenantId, UUID skuId, String serialNumber, UUID warehouseId, Instant now) {
        return new Serial(tenantId, skuId, serialNumber, warehouseId, now);
    }

    /** Asigna el serial a un envio que aun no ha salido; si ya esta en otro activo, 409 CONFLICT. */
    public void assignTo(UUID shipmentId, Instant now) {
        Objects.requireNonNull(shipmentId, "shipmentId");
        if (activeShipmentId != null && !activeShipmentId.equals(shipmentId)) {
            throw new DomainException(ErrorCode.CONFLICT,
                    "El serial " + serialNumber + " ya esta en un envio activo");
        }
        if (status != SerialStatus.IN_STOCK && status != SerialStatus.RETURNED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "El serial " + serialNumber + " no esta disponible para despacho; estado: " + status);
        }
        this.activeShipmentId = shipmentId;
        this.updatedAt = now;
    }

    /** El envio sale de bodega: el serial queda en transito. */
    public void markInTransit(Instant now) {
        if (status != SerialStatus.IN_STOCK && status != SerialStatus.RETURNED) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "El serial " + serialNumber + " no puede despacharse en estado " + status);
        }
        this.status = SerialStatus.IN_TRANSIT;
        this.updatedAt = now;
    }

    /** Entrega confirmada: el serial queda DELIVERED y libre de un envio activo. */
    public void markDelivered(Instant now) {
        if (status != SerialStatus.IN_TRANSIT) {
            throw new DomainException(ErrorCode.ILLEGAL_STATE_TRANSITION,
                    "Solo un serial IN_TRANSIT puede entregarse; estado: " + status);
        }
        this.status = SerialStatus.DELIVERED;
        this.activeShipmentId = null;
        this.updatedAt = now;
    }

    /** El envio se cancela antes de salir: el serial vuelve a estar disponible en bodega. */
    public void releaseFromShipment(Instant now) {
        if (activeShipmentId != null) {
            this.activeShipmentId = null;
        }
        if (status == SerialStatus.IN_TRANSIT) {
            this.status = SerialStatus.IN_STOCK;
        }
        this.updatedAt = now;
    }

    /** RMA recibido con reposicion: el serial vuelve al inventario y puede reutilizarse. */
    public void markReturnedToStock(UUID warehouseId, Instant now) {
        this.status = SerialStatus.RETURNED;
        if (warehouseId != null) {
            this.warehouseId = warehouseId;
        }
        this.activeShipmentId = null;
        this.updatedAt = now;
    }

    /** RMA sin reposicion: el serial se da de baja. */
    public void markScrapped(Instant now) {
        this.status = SerialStatus.SCRAPPED;
        this.activeShipmentId = null;
        this.updatedAt = now;
    }

    private static String requireSerialNumber(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El numero de serial es obligatorio");
        }
        String value = raw.trim();
        if (value.length() > 120) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "El numero de serial supera 120 caracteres");
        }
        return value;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getSkuId() {
        return skuId;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public SerialStatus getStatus() {
        return status;
    }

    public UUID getWarehouseId() {
        return warehouseId;
    }

    public java.time.LocalDate getWarrantyStart() {
        return warrantyStart;
    }

    public java.time.LocalDate getWarrantyEnd() {
        return warrantyEnd;
    }

    public UUID getActiveShipmentId() {
        return activeShipmentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version;
    }
}
