package com.nexsys.marketplace.subscriptions.domain;

/**
 * Maquina de estados de la suscripcion (WF-34): {@code DRAFT -> PROVISIONING -> ACTIVE -> PAST_DUE ->
 * SUSPENDED -> CANCELLED/EXPIRED}; alterno {@code PROVISIONING_FAILED} tras agotar los 5 intentos de
 * aprovisionamiento (WF-37). Solo {@code ACTIVE} y {@code PAST_DUE} aceptan cambios de asientos; nunca
 * se factura mientras la suscripcion esta en {@code PROVISIONING}.
 */
public enum SubscriptionStatus {
    DRAFT,
    PROVISIONING,
    ACTIVE,
    PAST_DUE,
    SUSPENDED,
    CANCELLED,
    EXPIRED,
    PROVISIONING_FAILED
}
