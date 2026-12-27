package com.nexsys.marketplace.shared.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

/**
 * Valor monetario del dominio. No usa double y conserva la moneda en cada operacion.
 */
public record Money(BigDecimal amount, Currency currency) {

    private static final int SCALE = 4;

    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        if (amount.signum() < 0) {
            throw new IllegalArgumentException("El monto no puede ser negativo");
        }
        amount = amount.setScale(SCALE, RoundingMode.HALF_UP);
    }

    public static Money of(String amount, String currencyCode) {
        return new Money(new BigDecimal(amount), Currency.getInstance(currencyCode));
    }

    public static Money zero(String currencyCode) {
        return new Money(BigDecimal.ZERO, Currency.getInstance(currencyCode));
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money multiply(BigDecimal quantity) {
        Objects.requireNonNull(quantity, "quantity");
        if (quantity.signum() < 0) {
            throw new IllegalArgumentException("La cantidad no puede ser negativa");
        }
        return new Money(amount.multiply(quantity), currency);
    }

    public Money multiply(int quantity) {
        return multiply(BigDecimal.valueOf(quantity));
    }

    /** Multiplicacion por un factor no negativo (WF-18): conserva la escala 4 y la moneda. */
    public Money times(BigDecimal factor) {
        return multiply(factor);
    }

    /** Resta de la misma moneda; un resultado negativo es ilegal (el piso se evalua antes, en BigDecimal). */
    public Money minus(Money other) {
        requireSameCurrency(other);
        BigDecimal result = amount.subtract(other.amount);
        if (result.signum() < 0) {
            throw new IllegalArgumentException("El resultado no puede ser negativo");
        }
        return new Money(result, currency);
    }

    /** El menor de dos montos de la misma moneda. */
    public Money min(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount) <= 0 ? this : other;
    }

    /** Redondea el monto a las unidades menores de la moneda (HALF_UP). */
    public Money rounded(int minorUnits) {
        if (minorUnits < 0 || minorUnits > 4) {
            throw new IllegalArgumentException("Unidades menores fuera de rango: " + minorUnits);
        }
        return new Money(amount.setScale(minorUnits, RoundingMode.HALF_UP), currency);
    }

    /**
     * Reparte el monto entre {@code parts} partes iguales en unidades menores de la moneda, sin perder ni
     * crear dinero: la suma de las partes es siempre el monto redondeado a la unidad menor (WF-18). El
     * residuo (a lo sumo {@code parts - 1} unidades menores) se asigna una a una a las primeras partes.
     */
    public List<Money> allocate(int parts) {
        if (parts <= 0) {
            throw new IllegalArgumentException("El numero de partes debe ser positivo");
        }
        int minorUnits = Math.max(currency.getDefaultFractionDigits(), 0);
        BigDecimal totalMinor = amount.setScale(minorUnits, RoundingMode.HALF_UP).movePointRight(minorUnits);
        BigDecimal[] quotientAndRemainder = totalMinor.divideAndRemainder(BigDecimal.valueOf(parts));
        int remainder = quotientAndRemainder[1].intValue();
        List<Money> allocations = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            BigDecimal units = quotientAndRemainder[0].add(i < remainder ? BigDecimal.ONE : BigDecimal.ZERO);
            allocations.add(new Money(units.movePointLeft(minorUnits), currency));
        }
        return allocations;
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                    "No se pueden sumar montos en monedas distintas: " + currency + " y " + other.currency
            );
        }
    }
}
