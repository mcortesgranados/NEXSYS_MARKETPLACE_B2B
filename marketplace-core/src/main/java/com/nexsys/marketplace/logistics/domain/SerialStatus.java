package com.nexsys.marketplace.logistics.domain;

/** Estado de un serial (unidad trazable): sale de bodega en un envio y vuelve o se da de baja con un RMA. */
public enum SerialStatus {
    IN_STOCK,
    IN_TRANSIT,
    DELIVERED,
    RETURNED,
    SCRAPPED
}
