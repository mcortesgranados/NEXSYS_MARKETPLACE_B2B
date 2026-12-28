package com.nexsys.marketplace.subscriptions.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Prorrateo de asientos con convencion <b>ACT/365</b> (WF-34): dias reales entre la fecha efectiva y el
 * fin de la vigencia sobre una base fija de 365 dias, aplicado al precio anual por asiento
 * ({@code unitPrice} es precio mensual por asiento, por lo que el anual es {@code unitPrice * 12}).
 * Un delta negativo resta (da credito) y un delta cero o sin dias por consumir da cero.
 */
public final class SeatProration {

    public static final int BASIS_DAYS = 365;
    private static final int SCALE = 4;

    private SeatProration() {
    }

    public static BigDecimal prorate(int delta, BigDecimal monthlyUnitPrice, LocalDate effectiveDate, LocalDate endDate) {
        long days = ChronoUnit.DAYS.between(effectiveDate, endDate);
        if (delta == 0 || days <= 0) {
            return BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal annualPerSeat = monthlyUnitPrice.multiply(BigDecimal.valueOf(12));
        return annualPerSeat.multiply(BigDecimal.valueOf(delta)).multiply(BigDecimal.valueOf(days))
                .divide(BigDecimal.valueOf(BASIS_DAYS), SCALE, RoundingMode.HALF_UP);
    }

    /** Importe no consumido de la vigencia a partir de {@code from}: base para la nota credito de cancelacion. */
    public static BigDecimal unusedAmount(int seats, BigDecimal monthlyUnitPrice, LocalDate from, LocalDate endDate) {
        BigDecimal raw = prorate(seats, monthlyUnitPrice, from, endDate);
        return raw.signum() < 0 ? BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP) : raw;
    }
}
