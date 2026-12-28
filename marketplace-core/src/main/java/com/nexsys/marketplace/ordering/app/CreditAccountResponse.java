package com.nexsys.marketplace.ordering.app;

import com.nexsys.marketplace.ordering.domain.CreditAccount;

import java.math.BigDecimal;
import java.util.UUID;

/** Lectura de una linea de credito del partner (WF-27): saldos y disponible. */
public record CreditAccountResponse(
        UUID id,
        UUID partnerId,
        String currency,
        BigDecimal limitAmount,
        BigDecimal reservedAmount,
        BigDecimal consumedAmount,
        BigDecimal availableAmount,
        long version
) {

    public static CreditAccountResponse from(CreditAccount account) {
        return new CreditAccountResponse(account.getId(), account.getPartnerId(), account.getCurrency(),
                account.getLimitAmount(), account.getReservedAmount(), account.getConsumedAmount(),
                account.available(), account.getVersion());
    }
}
