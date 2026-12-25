package com.nexsys.marketplace.ordering.domain;

/**
 * Estados de la orden de venta (SM-02). El camino principal es
 * {@code DRAFT -> PENDING_VALIDATION -> CONFIRMED -> ALLOCATED -> PARTIALLY_FULFILLED -> FULFILLED -> INVOICED -> CLOSED};
 * los alternos son {@code ON_HOLD}, {@code BACKORDER}, {@code CANCELLED} y {@code RETURNED}.
 */
public enum SalesOrderStatus {
    DRAFT,
    PENDING_VALIDATION,
    CONFIRMED,
    ALLOCATED,
    PARTIALLY_FULFILLED,
    FULFILLED,
    INVOICED,
    CLOSED,
    ON_HOLD,
    BACKORDER,
    CANCELLED,
    RETURNED
}
