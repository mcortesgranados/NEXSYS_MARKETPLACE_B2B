package com.nexsys.marketplace.ordering.domain;

/**
 * Resultado de la verificacion de cupo de la orden. {@code PENDING} mientras no se confirma,
 * {@code APPROVED} al confirmar, {@code REJECTED} cuando el cupo no alcanza y {@code RELEASED} cuando
 * una orden confirmada se cancela y devuelve el cupo.
 */
public enum CreditStatus {
    PENDING,
    APPROVED,
    REJECTED,
    RELEASED
}
