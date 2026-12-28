package com.nexsys.marketplace.logistics.domain;

/**
 * Estado de un envio (SM-06): {@code CREATED -> PICKING -> SHIPPED -> IN_TRANSIT -> DELIVERED}; alternos
 * {@code FAILED}, {@code RETURNED} y {@code CANCELLED}. Solo se cambia con los metodos de {@link Shipment}.
 */
public enum ShipmentStatus {
    CREATED,
    PICKING,
    SHIPPED,
    IN_TRANSIT,
    DELIVERED,
    FAILED,
    RETURNED,
    CANCELLED
}
