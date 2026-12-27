package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** WF-18: reparto de residuos (Money.allocate), redondeo de lineas con ajuste al mayor, impuesto y registro de monedas. */
class RoundingPolicyTest {

    @Test
    void tres_lineas_con_fracciones_de_centavo_dejan_el_residuo_visible_en_la_linea_mayor() {
        List<Money> raw = List.of(Money.of("333.3333", "COP"), Money.of("333.3333", "COP"), Money.of("333.3334", "COP"));

        RoundedLines result = RoundingPolicy.roundLines(raw, 2);

        assertEquals(Money.of("333.33", "COP"), result.lines().get(0));
        assertEquals(Money.of("333.33", "COP"), result.lines().get(1));
        assertEquals(Money.of("333.34", "COP"), result.lines().get(2));
        assertEquals(Money.of("1000.00", "COP"), result.total());
        assertEquals(Money.of("0.01", "COP"), result.roundingAdjustment());
        assertEquals(2, result.adjustedLineIndex());
        BigDecimal sum = result.lines().stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(result.total().amount(), sum);
    }

    @Test
    void sin_residuo_no_hay_ajuste() {
        RoundedLines result = RoundingPolicy.roundLines(List.of(Money.of("10.00", "USD"), Money.of("20.00", "USD")), 2);

        assertEquals(Money.of("0.00", "USD"), result.roundingAdjustment());
        assertEquals(Money.of("30.00", "USD"), result.total());
        assertThrows(IllegalArgumentException.class, () -> RoundingPolicy.roundLines(List.of(), 2));
        assertThrows(IllegalArgumentException.class,
                () -> RoundingPolicy.roundLines(List.of(Money.of("1", "USD"), Money.of("1", "COP")), 2));
    }

    @Test
    void allocate_reparte_sin_perder_ni_crear_dinero() {
        List<Money> parts = Money.of("100.00", "COP").allocate(3);

        assertEquals(List.of(Money.of("33.34", "COP"), Money.of("33.33", "COP"), Money.of("33.33", "COP")), parts);
        assertEquals(Money.of("100.00", "COP").amount(),
                parts.stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(List.of(), List.of());
        assertEquals(4, Money.zero("COP").allocate(4).size());
        assertTrue(Money.zero("COP").allocate(4).stream().allMatch(m -> m.amount().signum() == 0));
    }

    @Test
    void operaciones_de_money_validan_moneda_y_no_negatividad() {
        Money base = Money.of("100.00", "COP");

        assertEquals(Money.of("250.00", "COP"), base.times(new BigDecimal("2.5")));
        assertEquals(Money.of("40.00", "COP"), base.minus(Money.of("60.00", "COP")));
        assertEquals(Money.of("100.00", "COP"), base.min(Money.of("150.00", "COP")));
        assertThrows(IllegalArgumentException.class, () -> base.minus(Money.of("100.01", "COP")));
        assertThrows(IllegalArgumentException.class, () -> base.plus(Money.of("1", "USD")));
        assertThrows(IllegalArgumentException.class, () -> base.minus(Money.of("1", "USD")));
    }

    @Test
    void impuesto_de_linea_y_categoria_exenta() {
        assertTrue(TaxCalculator.isExempt("EXEMPT"));
        assertTrue(TaxCalculator.isExempt(" exempt "));
        assertEquals(Money.of("19.00", "COP"), TaxCalculator.tax(Money.of("100.00", "COP"), new BigDecimal("19"), 2));
        assertEquals(Money.of("0.01", "COP"), TaxCalculator.tax(Money.of("0.03", "COP"), new BigDecimal("19"), 2));
        assertEquals(Money.of("0.00", "COP"), TaxCalculator.tax(Money.of("100.00", "COP"), BigDecimal.ZERO, 2));
    }

    @Test
    void currency_registry_usa_la_fila_vigente_y_cae_a_iso_4217() {
        CurrencyRegistry registry = new CurrencyRegistry(List.of(
                new CurrencyConfigRow("COP", 2, LocalDate.of(2020, 1, 1), null),
                new CurrencyConfigRow("JPY", 0, LocalDate.of(2020, 1, 1), null),
                new CurrencyConfigRow("USD", 4, LocalDate.of(2030, 1, 1), null)));

        assertEquals(2, registry.minorUnits("COP", LocalDate.of(2026, 6, 15)));
        assertEquals(0, registry.minorUnits("JPY", LocalDate.of(2026, 6, 15)));
        assertEquals(2, registry.minorUnits("USD", LocalDate.of(2026, 6, 15)));
        assertEquals(4, registry.minorUnits("USD", LocalDate.of(2030, 1, 1)));
        assertEquals(2, CurrencyRegistry.empty().minorUnits("EUR", LocalDate.of(2026, 6, 15)));
        assertThrows(IllegalArgumentException.class, () -> registry.minorUnits("ZZZ", LocalDate.of(2026, 6, 15)));
    }
}
