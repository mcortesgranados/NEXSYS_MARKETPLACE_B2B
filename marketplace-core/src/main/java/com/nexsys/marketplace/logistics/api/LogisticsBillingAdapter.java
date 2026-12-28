package com.nexsys.marketplace.logistics.api;

import com.nexsys.marketplace.billing.api.CreditNoteFacade;
import com.nexsys.marketplace.logistics.domain.CreditNotePort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Adaptador de {@link CreditNotePort} sobre la fachada publica de facturacion (PKG-02). */
@Component
public class LogisticsBillingAdapter implements CreditNotePort {

    private final CreditNoteFacade billing;

    public LogisticsBillingAdapter(CreditNoteFacade billing) {
        this.billing = billing;
    }

    @Override
    public Optional<CreditNoteRef> creditOrder(UUID orderId, BigDecimal amount, String reason, UUID actorId) {
        return billing.creditOrder(orderId, amount, reason, actorId)
                .map(result -> new CreditNoteRef(result.invoiceId(), result.creditNoteId(), result.amount(),
                        result.invoiceStatus()));
    }
}
