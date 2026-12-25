package com.nexsys.marketplace.ordering.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Puerto de verificacion de cupo del partner. Lo implementa {@code billing} cuando exista WF-27
 * ({@code credit_account} + vista {@code credit_exposure}); en este corte hay un stub documentado en
 * {@code ordering.infra}.
 */
public interface CreditCheckPort {

    boolean hasAvailableCredit(UUID tenantId, UUID partnerId, BigDecimal amount, String currency);
}
