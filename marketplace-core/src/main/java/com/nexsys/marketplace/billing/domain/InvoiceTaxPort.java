package com.nexsys.marketplace.billing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Puerto de calculo de impuesto para facturacion; delega en la fachada publica de pricing. */
public interface InvoiceTaxPort {

    TaxResult tax(BigDecimal net, String currency, String country, String category, LocalDate issueDate);

    record TaxResult(BigDecimal rate, BigDecimal taxAmount, int minorUnits) {
    }
}
