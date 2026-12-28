package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.ordering.app.CreditService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

/** Fachada publica del libro de cupo para billing (E9). */
@Service
public class CreditFacade {

    private final CreditService creditService;

    public CreditFacade(CreditService creditService) {
        this.creditService = creditService;
    }

    public void settleInvoice(UUID tenantId, UUID partnerId, BigDecimal reservedForOrder, BigDecimal invoiceTotal,
                              String currency) {
        creditService.settleInvoice(tenantId, partnerId, reservedForOrder, invoiceTotal, currency);
    }

    public void applyPayment(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        creditService.applyPayment(tenantId, partnerId, amount, currency);
    }

    /** Reserva cupo para una renovacion de suscripcion (WF-36); lanza CREDIT_LIMIT_EXCEEDED si no alcanza. */
    public void reserve(UUID tenantId, UUID partnerId, BigDecimal amount, String currency) {
        creditService.reserve(tenantId, partnerId, amount, currency);
    }
}
