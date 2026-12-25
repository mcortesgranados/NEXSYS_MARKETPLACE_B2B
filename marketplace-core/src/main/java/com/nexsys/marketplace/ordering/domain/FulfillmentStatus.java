package com.nexsys.marketplace.ordering.domain;

/** Estado de un cumplimiento (orden de preparacion/envio) asociado a una linea de la orden. */
public enum FulfillmentStatus {
    PENDING,
    IN_PROGRESS,
    SHIPPED,
    DELIVERED,
    CANCELLED
}
