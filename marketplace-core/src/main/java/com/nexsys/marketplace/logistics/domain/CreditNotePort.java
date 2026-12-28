package com.nexsys.marketplace.logistics.domain;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de facturacion para logistica (WF-39): emitir la nota credito de un RMA sin reposicion
 * sobre la factura activa de la orden. Lo implementa {@code logistics.api.LogisticsBillingAdapter}
 * sobre {@code billing.api.CreditNoteFacade}.
 */
public interface CreditNotePort {

    /** Vacio si la orden no tiene factura activa. */
    Optional<CreditNoteRef> creditOrder(UUID orderId, BigDecimal amount, String reason, UUID actorId);

    record CreditNoteRef(UUID invoiceId, UUID creditNoteId, BigDecimal amount, String invoiceStatus) {
    }
}
