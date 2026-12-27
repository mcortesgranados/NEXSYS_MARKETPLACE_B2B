package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.Money;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.BigRange;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Scale;
import net.jqwik.api.constraints.Size;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WF-18 (propiedades): con lineas aleatorias, la suma de las lineas redondeadas es igual al total directo
 * redondeado (el residuo nunca se pierde) y {@code allocate} siempre suma el total en unidades menores.
 */
class MoneyRoundingPropertyTest {

    @Property(tries = 150)
    void la_suma_de_lineas_redondeadas_es_el_total(@ForAll @Size(min = 1, max = 8) List<@Scale(4) BigDecimal> amounts)
            throws Exception {
        List<Money> raw = new ArrayList<>();
        for (BigDecimal amount : amounts) {
            raw.add(new Money(amount.abs().add(new BigDecimal("0.0001")), java.util.Currency.getInstance("COP")));
        }

        RoundedLines result = RoundingPolicy.roundLines(raw, 2);

        BigDecimal sum = result.lines().stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(result.total().amount(), sum);
        BigDecimal rawSum = raw.stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal(rawSum.toPlainString()).setScale(2, RoundingMode.HALF_UP),
                result.total().amount().setScale(2, RoundingMode.HALF_UP));
    }

    @Property(tries = 150)
    void allocate_suma_el_total_en_unidades_menores(@ForAll @Scale(4) @BigRange(min = "0", max = "1000000") BigDecimal amount,
                                                    @ForAll @IntRange(min = 1, max = 12) int parts) {
        Money total = new Money(amount.abs(), java.util.Currency.getInstance("COP")).rounded(2);

        List<Money> allocations = total.allocate(parts);

        assertEquals(parts, allocations.size());
        BigDecimal sum = allocations.stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(total.amount(), sum);
        assertTrue(allocations.stream().allMatch(m -> m.amount().signum() >= 0));
    }
}
