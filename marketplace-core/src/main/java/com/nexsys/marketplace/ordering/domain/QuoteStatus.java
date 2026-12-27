package com.nexsys.marketplace.ordering.domain;

/** Estados de la cotizacion (WF-23 y WF-24): DRAFT -> PENDING_APPROVAL -> APPROVED -> SENT -> ACCEPTED -> CONVERTED; alternos REJECTED, EXPIRED, SUPERSEDED, CANCELLED. En WF-23 solo se usa DRAFT. */
public enum QuoteStatus {
    DRAFT,
    PENDING_APPROVAL,
    APPROVED,
    SENT,
    ACCEPTED,
    CONVERTED,
    REJECTED,
    EXPIRED,
    SUPERSEDED,
    CANCELLED
}
