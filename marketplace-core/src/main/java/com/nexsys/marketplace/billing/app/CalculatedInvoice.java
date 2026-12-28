package com.nexsys.marketplace.billing.app;

import com.nexsys.marketplace.billing.domain.InvoiceLineDraft;

import java.math.BigDecimal;
import java.util.List;

public record CalculatedInvoice(
        List<InvoiceLineDraft> lines,
        BigDecimal subtotal,
        BigDecimal taxTotal,
        BigDecimal roundingTotal,
        BigDecimal total,
        int minorUnits
) {
}
