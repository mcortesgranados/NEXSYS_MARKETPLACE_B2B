package com.nexsys.marketplace.billing.api;

import com.nexsys.marketplace.billing.app.InvoiceService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Fachada publica de notas credito para otros contextos (WF-39): Logistics la usa para acreditar la
 * factura de la orden cuando un RMA se resuelve sin reposicion ({@code SCRAP}).
 */
@Service
public class CreditNoteFacade {

    private final InvoiceService invoices;

    public CreditNoteFacade(InvoiceService invoices) {
        this.invoices = invoices;
    }

    /** Emite la nota credito sobre la factura activa de la orden; vacio si la orden no tiene factura. */
    public Optional<CreditNoteResult> creditOrder(UUID orderId, BigDecimal amount, String reason, UUID actorId) {
        return invoices.creditOrderInvoice(orderId, amount, reason, actorId)
                .map(result -> new CreditNoteResult(result.invoiceId(), result.creditNoteId(), result.amount(),
                        result.invoiceStatus()));
    }

    public record CreditNoteResult(UUID invoiceId, UUID creditNoteId, BigDecimal amount, String invoiceStatus) {
    }
}
