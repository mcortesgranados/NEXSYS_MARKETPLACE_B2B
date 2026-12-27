package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.CurrencyConfigPort;
import com.nexsys.marketplace.pricing.domain.CurrencyRegistry;
import com.nexsys.marketplace.pricing.domain.FxRatePort;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.domain.Money;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;

/**
 * Conversion de moneda (WF-18, 05 §4.4): exige una tasa registrada en {@code fx_rate} con fecha igual o
 * anterior a la pedida; si no existe es {@code 422 FX_RATE_UNAVAILABLE}. Primero convierte y despues
 * redondea a la unidad menor de la moneda destino ({@link CurrencyRegistry}).
 */
@Service
public class FxRateService {

    private final FxRatePort fxRates;
    private final CurrencyConfigPort currencyConfig;
    private final Clock clock;

    public FxRateService(FxRatePort fxRates, CurrencyConfigPort currencyConfig, Clock clock) {
        this.fxRates = fxRates;
        this.currencyConfig = currencyConfig;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ConversionResponse convert(ConvertAmountRequest request) {
        LocalDate date = request.onDate() == null ? LocalDate.now(clock) : request.onDate();
        String base = normalize(request.baseCurrency());
        String quote = normalize(request.quoteCurrency());
        if (base.equals(quote)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "La moneda origen y destino deben ser distintas");
        }
        BigDecimal rate = fxRates.findRate(base, quote, date)
                .orElseThrow(() -> new DomainException(ErrorCode.FX_RATE_UNAVAILABLE,
                        "Sin tasa " + base + "->" + quote + " registrada en o antes de " + date));
        int minorUnits = new CurrencyRegistry(currencyConfig.findByCurrency(quote)).minorUnits(quote, date);
        Money converted = convert(new Money(request.amount(), Currency.getInstance(base)), quote, rate, minorUnits);
        return new ConversionResponse(base, quote, rate.toPlainString(), date.toString(),
                request.amount().setScale(minorUnits, java.math.RoundingMode.HALF_UP).toPlainString(),
                converted.amount().setScale(minorUnits, java.math.RoundingMode.HALF_UP).toPlainString(), minorUnits);
    }

    @Transactional(readOnly = true)
    public CurrencyConfigResponse minorUnits(String currency, LocalDate onDate) {
        LocalDate date = onDate == null ? LocalDate.now(clock) : onDate;
        String code = normalize(currency);
        int units = new CurrencyRegistry(currencyConfig.findByCurrency(code)).minorUnits(code, date);
        return new CurrencyConfigResponse(code, units, date.toString());
    }

    /** Convierte y redondea a las unidades menores de la moneda destino (HALF_UP). */
    Money convert(Money money, String target, BigDecimal rate, int minorUnits) {
        return new Money(money.amount().multiply(rate), Currency.getInstance(target)).rounded(minorUnits);
    }

    private static String normalize(String currency) {
        String code = currency.trim().toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(code);
        } catch (IllegalArgumentException error) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Moneda ISO 4217 desconocida: " + currency);
        }
        return code;
    }
}
