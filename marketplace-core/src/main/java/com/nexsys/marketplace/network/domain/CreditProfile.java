package com.nexsys.marketplace.network.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Perfil de credito de un partner (WF-07): limite, moneda, plazo de pago y estado de riesgo.
 * {@code canOrder(amount, currency)} es la regla que consulta la confirmacion de la orden: un partner
 * en riesgo {@code BLOCKED} no puede confirmar nada; el monto debe ir en la moneda del credito y no
 * superar el limite (el consumo del libro {@code CreditAccount} llega con WF-27).
 */
public record CreditProfile(BigDecimal limit, String currency, int paymentTermsDays, PartnerRiskStatus riskStatus) {

    public CreditProfile {
        Objects.requireNonNull(limit, "limit");
        Objects.requireNonNull(currency, "currency");
        Objects.requireNonNull(riskStatus, "riskStatus");
    }

    public boolean canOrder(BigDecimal amount, String currency) {
        if (riskStatus == PartnerRiskStatus.BLOCKED) {
            return false;
        }
        if (amount == null || amount.signum() < 0 || currency == null) {
            return false;
        }
        if (!currency.trim().equalsIgnoreCase(this.currency)) {
            return false;
        }
        return amount.compareTo(limit) <= 0;
    }
}

