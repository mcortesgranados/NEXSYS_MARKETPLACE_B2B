package com.nexsys.marketplace.ordering.domain;

/** Estado del carrito (WF-22): ACTIVE -> EXPIRED (job) | CONVERTED (lo marca la cotizacion, WF-23). */
public enum CartStatus {
    ACTIVE,
    EXPIRED,
    CONVERTED
}
