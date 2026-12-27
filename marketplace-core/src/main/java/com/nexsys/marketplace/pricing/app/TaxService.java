package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.CurrencyConfigPort;
import com.nexsys.marketplace.pricing.domain.CurrencyRegistry;
import com.nexsys.marketplace.pricing.domain.TaxCalculator;
import com.nexsys.marketplace.pricing.domain.TaxRatePort;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.domain.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;

/**
 * Impuesto de una linea (WF-18, 05 §4.5): {@code EXEMPT} es 0 % sin consultar tasa; para el resto exige
 * una tasa vigente por pais y {@code tax_category} (si no, {@code 422 TAX_RATE_UNAVAILABLE}). El importe
 * se redondea HALF_UP a la unidad menor y el total es base redondeada + impuesto.
 */
@Service
public class TaxService {

    private final TaxRatePort taxRates;
    private final CurrencyConfigPort currencyConfig;
    private final Clock clock;

    public TaxService(TaxRatePort taxRates, CurrencyConfigPort currencyConfig, Clock clock) {
        this.taxRates = taxRates;
        this.currencyConfig = currencyConfig;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TaxResponse tax(TaxRequest request) {
        LocalDate date = request.onDate() == null ? LocalDate.now(clock) : request.onDate();
        String currency = request.currency().trim().toUpperCase(Locale.ROOT);
        String country = request.country().trim().toUpperCase(Locale.ROOT);
        String category = request.taxCategory().trim().toUpperCase(Locale.ROOT);
        Money base = new Money(request.amount(), Currency.getInstance(currency));
        int minorUnits = new CurrencyRegistry(currencyConfig.findByCurrency(currency)).minorUnits(currency, date);
        boolean exempt = TaxCalculator.isExempt(category);
        BigDecimal rate;
        if (exempt) {
            rate = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        } else {
            rate = taxRates.findRate(country, category, date)
                    .orElseThrow(() -> new DomainException(ErrorCode.TAX_RATE_UNAVAILABLE,
                            "Sin tasa de impuesto vigente para " + country + "/" + category + " en " + date));
        }
        Money roundedBase = base.rounded(minorUnits);
        Money tax = TaxCalculator.tax(roundedBase, rate, minorUnits);
        Money total = roundedBase.plus(tax).rounded(minorUnits);
        return new TaxResponse(country, category, rate.toPlainString(), format(roundedBase, minorUnits),
                format(tax, minorUnits), format(total, minorUnits), minorUnits, exempt);
    }

    private static String format(Money money, int minorUnits) {
        return money.amount().setScale(minorUnits, RoundingMode.HALF_UP).toPlainString();
    }
}
