package com.nexsys.marketplace.billing.api;

import com.nexsys.marketplace.billing.domain.InvoiceTaxPort;
import com.nexsys.marketplace.pricing.api.InvoiceTaxFacade;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;

@Component
public class PricingInvoiceTaxAdapter implements InvoiceTaxPort {

    private final InvoiceTaxFacade taxes;

    public PricingInvoiceTaxAdapter(InvoiceTaxFacade taxes) {
        this.taxes = taxes;
    }

    @Override
    public TaxResult tax(BigDecimal net, String currency, String country, String category, LocalDate issueDate) {
        InvoiceTaxFacade.TaxView view = taxes.tax(net, currency, country, category, issueDate);
        return new TaxResult(view.rate(), view.taxAmount(), view.minorUnits());
    }
}
