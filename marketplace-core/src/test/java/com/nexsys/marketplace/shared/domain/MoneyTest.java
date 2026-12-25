package com.nexsys.marketplace.shared.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MoneyTest {

    @Test
    void sumaMontosDeLaMismaMoneda() {
        Money result = Money.of("10", "COP").plus(Money.of("20.50", "COP"));

        assertEquals(new BigDecimal("30.5000"), result.amount());
        assertEquals("COP", result.currency().getCurrencyCode());
    }

    @Test
    void rechazaSumaDeMonedasDistintas() {
        assertThrows(IllegalArgumentException.class, () ->
                Money.of("10", "COP").plus(Money.of("10", "USD"))
        );
    }

    @Test
    void rechazaMontoNegativo() {
        assertThrows(IllegalArgumentException.class, () -> Money.of("-1", "COP"));
    }

    @Test
    void multiplicaPorCantidad() {
        Money result = Money.of("1000", "COP").multiply(3);

        assertEquals(new BigDecimal("3000.0000"), result.amount());
    }
}
