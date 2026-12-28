package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.Invoice;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record InvoiceResponse(
        UUID id,
        UUID partnerId,
        String sourceType,
        UUID sourceId,
        UUID orderId,
        String invoiceNumber,
        String status,
        String currency,
        BigDecimal subtotal,
        BigDecimal taxTotal,
        BigDecimal roundingTotal,
        BigDecimal total,
        BigDecimal paidAmount,
        BigDecimal creditedAmount,
        BigDecimal outstandingAmount,
        BigDecimal fxRate,
        LocalDate fxRateDate,
        String fxSource,
        Instant issuedAt,
        LocalDate dueAt,
        String externalRef,
        long version,
        List<InvoiceLineResponse> lines,
        List<CreditNoteResponse> creditNotes,
        List<PaymentResponse> payments
) {

    public static InvoiceResponse from(Invoice invoice) {
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getPartnerId(),
                invoice.getSourceType().name(),
                invoice.getSourceId(),
                invoice.getOrderId(),
                invoice.getInvoiceNumber(),
                invoice.getStatus().name(),
                invoice.getCurrency(),
                invoice.getSubtotal(),
                invoice.getTaxTotal(),
                invoice.getRoundingTotal(),
                invoice.getTotal(),
                invoice.paidAmount(),
                invoice.creditedAmount(),
                invoice.outstanding(),
                invoice.getFxRate(),
                invoice.getFxRateDate(),
                invoice.getFxSource(),
                invoice.getIssuedAt(),
                invoice.getDueAt(),
                invoice.getExternalRef(),
                invoice.getVersion(),
                invoice.getLines().stream().map(InvoiceLineResponse::from).toList(),
                invoice.getCreditNotes().stream().map(CreditNoteResponse::from).toList(),
                invoice.getPayments().stream().map(PaymentResponse::from).toList()
        );
    }
}
