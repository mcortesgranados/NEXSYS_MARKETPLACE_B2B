package com.nexsys.marketplace.shared.domain;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.LongRange;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WF-01: jqwik queda enganchado al build con una propiedad del dinero (suma conmutativa, escala 4,
 * sin perder centavos). Las propiedades de prorrateo y redondeo llegan con WF-18.
 */
class MoneyPropertyTest {

    @Property(tries = 200)
    void la_suma_es_conmutativa_y_conserva_la_escala(
            @ForAll @LongRange(min = 0, max = 1_000_000_000L) long a,
            @ForAll @LongRange(min = 0, max = 1_000_000_000L) long b) {
        Money left = money(a);
        Money right = money(b);

        Money sum = left.plus(right);

        assertThat(sum).isEqualTo(right.plus(left));
        assertThat(sum.amount().scale()).isEqualTo(4);
        assertThat(sum.amount()).isEqualByComparingTo(left.amount().add(right.amount()));
    }

    private static Money money(long units) {
        return Money.of(BigDecimal.valueOf(units).movePointLeft(2).toPlainString(), "COP");
    }
}
