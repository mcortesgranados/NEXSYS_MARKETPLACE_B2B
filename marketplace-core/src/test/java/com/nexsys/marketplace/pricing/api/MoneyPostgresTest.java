package com.nexsys.marketplace.pricing.api;

import com.nexsys.marketplace.pricing.app.ConversionResponse;
import com.nexsys.marketplace.pricing.app.ConvertAmountRequest;
import com.nexsys.marketplace.pricing.app.CurrencyConfigResponse;
import com.nexsys.marketplace.pricing.app.FxRateService;
import com.nexsys.marketplace.pricing.app.TaxRequest;
import com.nexsys.marketplace.pricing.app.TaxResponse;
import com.nexsys.marketplace.pricing.app.TaxService;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.support.AbstractPostgresTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * WF-18 sobre PostgreSQL real (tablas globales de plataforma sembradas en {@code V11}): conversion con
 * tasa registrada (o {@code 422 FX_RATE_UNAVAILABLE} si no hay tasa en o antes de la fecha), impuesto
 * por pais y categoria con {@code EXEMPT} = 0 % (o {@code 422 TAX_RATE_UNAVAILABLE}), y unidades menores
 * de {@code currency_config} con respaldo ISO 4217.
 */
class MoneyPostgresTest extends AbstractPostgresTest {

    @Autowired
    private FxRateService fxRateService;

    @Autowired
    private TaxService taxService;


    @Test
    void convierte_con_la_tasa_registrada_y_falla_sin_tasa_vigente() {
        ConversionResponse conversion = fxRateService.convert(new ConvertAmountRequest(new BigDecimal("100.00"), "USD",
                "COP", LocalDate.of(2026, 6, 15)));

        assertThat(conversion.rate()).isEqualTo("4000.000000");
        assertThat(conversion.rateDate()).isEqualTo("2026-06-15");
        assertThat(conversion.convertedAmount()).isEqualTo("400000.00");
        assertThat(conversion.minorUnits()).isEqualTo(2);

        // Antes de la fecha de la unica tasa sembrada (2026-01-01) no hay tasa vigente.
        assertThatThrownBy(() -> fxRateService.convert(new ConvertAmountRequest(BigDecimal.ONE, "USD", "COP",
                LocalDate.of(2025, 12, 31))))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.FX_RATE_UNAVAILABLE));
        // Par sin tasa registrada.
        assertThatThrownBy(() -> fxRateService.convert(new ConvertAmountRequest(BigDecimal.ONE, "EUR", "COP",
                LocalDate.of(2026, 6, 15))))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.FX_RATE_UNAVAILABLE));
        // Misma moneda origen y destino: 400.
        assertThatThrownBy(() -> fxRateService.convert(new ConvertAmountRequest(BigDecimal.ONE, "COP", "COP",
                LocalDate.of(2026, 6, 15))))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void calcula_impuesto_por_categoria_con_exento_en_cero_y_falla_sin_tasa() {
        TaxResponse estandar = taxService.tax(new TaxRequest(new BigDecimal("1000.00"), "COP", "CO", "STANDARD",
                LocalDate.of(2026, 6, 15)));
        assertThat(estandar.ratePercent()).isEqualTo("19.0000");
        assertThat(estandar.baseAmount()).isEqualTo("1000.00");
        assertThat(estandar.taxAmount()).isEqualTo("190.00");
        assertThat(estandar.totalAmount()).isEqualTo("1190.00");
        assertThat(estandar.exempt()).isFalse();

        TaxResponse exento = taxService.tax(new TaxRequest(new BigDecimal("1000.00"), "COP", "CO", "exempt",
                LocalDate.of(2026, 6, 15)));
        assertThat(exento.exempt()).isTrue();
        assertThat(exento.taxAmount()).isEqualTo("0.00");
        assertThat(exento.totalAmount()).isEqualTo("1000.00");

        assertThatThrownBy(() -> taxService.tax(new TaxRequest(new BigDecimal("1000.00"), "COP", "CO", "LUJO",
                LocalDate.of(2026, 6, 15))))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.TAX_RATE_UNAVAILABLE));
        assertThatThrownBy(() -> taxService.tax(new TaxRequest(new BigDecimal("1000.00"), "COP", "JP", "STANDARD",
                LocalDate.of(2026, 6, 15))))
                .isInstanceOf(DomainException.class)
                .satisfies(error -> assertThat(((DomainException) error).errorCode())
                        .isEqualTo(ErrorCode.TAX_RATE_UNAVAILABLE));
    }

    @Test
    void unidades_menores_de_currency_config_con_respaldo_iso_4217() {
        CurrencyConfigResponse yenes = fxRateService.minorUnits("jpy", LocalDate.of(2026, 6, 15));

        assertThat(yenes.currency()).isEqualTo("JPY");
        assertThat(yenes.minorUnits()).isZero();
        assertThat(fxRateService.minorUnits("usd", LocalDate.of(2026, 6, 15)).minorUnits()).isEqualTo(2);
        assertThat(fxRateService.minorUnits("EUR", LocalDate.of(2026, 6, 15)).minorUnits()).isEqualTo(2);
        assertThatThrownBy(() -> fxRateService.minorUnits("ZZZ", LocalDate.of(2026, 6, 15)))
                .isInstanceOf(DomainException.class);
    }
}
