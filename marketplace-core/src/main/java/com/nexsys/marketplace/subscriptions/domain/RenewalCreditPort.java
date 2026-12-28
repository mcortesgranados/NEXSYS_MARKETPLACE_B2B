package com.nexsys.marketplace.subscriptions.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Puerto de cupo para la renovacion (WF-36): usa el libro de credito de Ordering a traves de su
 * fachada publica, nunca tablas ajenas. Devuelve {@code false} cuando el cupo no alcanza (la renovacion
 * queda {@code FAILED -> LAPSED}); la reserva corre en su propia transaccion para que un rechazo no
 * envenene la transaccion que registra el lapso.
 */
public interface RenewalCreditPort {

    boolean reserve(UUID tenantId, UUID partnerId, BigDecimal amount, String currency);
}
