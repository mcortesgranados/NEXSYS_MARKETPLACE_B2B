package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.TaxRequest;
import com.nexsys.marketplace.pricing.app.TaxResponse;
import com.nexsys.marketplace.pricing.app.TaxService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Fachada publica de impuesto para billing (E9). */
@Service
public class InvoiceTaxFacade {

    private final TaxService taxService;

    public InvoiceTaxFacade(TaxService taxService) {
        this.taxService = taxService;
    }

    public TaxView tax(BigDecimal net, String currency, String country, String category, LocalDate issueDate) {
        TaxResponse response = taxService.tax(new TaxRequest(net, currency, country, category, issueDate));
        return new TaxView(new BigDecimal(response.ratePercent()), new BigDecimal(response.taxAmount()),
                response.minorUnits());
    }

    public record TaxView(BigDecimal rate, BigDecimal taxAmount, int minorUnits) {
    }
}
