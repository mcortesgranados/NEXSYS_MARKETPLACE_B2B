package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.Money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

/**
 * Politica de redondeo (WF-18, 05 §4.1): se redondea solo en fronteras de moneda, con {@code HALF_UP} a
 * la unidad menor. {@link #roundLines(List, int)} redondea cada linea, calcula el total directo sobre la
 * suma sin redondear y asigna la diferencia (residuo de fracciones de centavo) a la linea de mayor
 * importe, de modo que {@code sum(line.total) == total} siempre. {@link #tax(Money, BigDecimal, int)}
 * calcula el impuesto de una base y lo redondea a la unidad menor.
 */
public final class RoundingPolicy {

    private RoundingPolicy() {
    }

    public static Money round(Money amount, int minorUnits) {
        return amount.rounded(minorUnits);
    }

    /** Redondea {@code rawLines} a {@code minorUnits}; el residuo queda visible y asignado a la linea mayor. */
    public static RoundedLines roundLines(List<Money> rawLines, int minorUnits) {
        if (rawLines == null || rawLines.isEmpty()) {
            throw new IllegalArgumentException("Se requiere al menos una linea");
        }
        Currency currency = rawLines.get(0).currency();
        BigDecimal rawSum = BigDecimal.ZERO;
        int largestIndex = 0;
        BigDecimal largest = new BigDecimal("-1");
        List<Money> rounded = new ArrayList<>(rawLines.size());
        for (int i = 0; i < rawLines.size(); i++) {
            Money line = rawLines.get(i);
            if (!line.currency().equals(currency)) {
                throw new IllegalArgumentException("No se pueden redondear lineas en monedas distintas");
            }
            rawSum = rawSum.add(line.amount());
            if (line.amount().compareTo(largest) > 0) {
                largest = line.amount();
                largestIndex = i;
            }
            rounded.add(line.rounded(minorUnits));
        }
        Money total = new Money(rawSum, currency).rounded(minorUnits);
        BigDecimal roundedSum = rounded.stream().map(Money::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal adjustment = total.amount().subtract(roundedSum);
        if (adjustment.signum() != 0) {
            Money adjusted = new Money(rounded.get(largestIndex).amount().add(adjustment), currency);
            rounded.set(largestIndex, adjusted);
        }
        return new RoundedLines(List.copyOf(rounded), total,
                new Money(adjustment.abs(), currency), largestIndex);
    }

    /** Impuesto = base x tasa% redondeado HALF_UP a la unidad menor de la moneda de la base. */
    public static Money tax(Money base, BigDecimal ratePercent, int minorUnits) {
        BigDecimal raw = base.amount().multiply(ratePercent).divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP);
        return new Money(raw, base.currency()).rounded(minorUnits);
    }
}
