package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.Invoice;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InvoiceSummaryResponse(
        UUID id,
        String invoiceNumber,
        String status,
        UUID partnerId,
        String currency,
        BigDecimal total,
        BigDecimal outstandingAmount,
        Instant issuedAt,
        LocalDate dueAt
) {

    public static InvoiceSummaryResponse from(Invoice invoice) {
        return new InvoiceSummaryResponse(
                invoice.getId(),
                invoice.getInvoiceNumber(),
                invoice.getStatus().name(),
                invoice.getPartnerId(),
                invoice.getCurrency(),
                invoice.getTotal(),
                invoice.outstanding(),
                invoice.getIssuedAt(),
                invoice.getDueAt()
        );
    }
}
