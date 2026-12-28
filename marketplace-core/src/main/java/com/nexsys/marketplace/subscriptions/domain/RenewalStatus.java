package com.nexsys.marketplace.subscriptions.domain;

/**
 * Maquina de estados de la renovacion (WF-36): {@code SCHEDULED -> QUOTED -> PENDING_PAYMENT -> RENEWED};
 * alternos {@code FAILED} (pago rechazado) y {@code LAPSED} (cierre sin pago).
 */
public enum RenewalStatus {
    SCHEDULED,
    QUOTED,
    PENDING_PAYMENT,
    RENEWED,
    FAILED,
    LAPSED
}
