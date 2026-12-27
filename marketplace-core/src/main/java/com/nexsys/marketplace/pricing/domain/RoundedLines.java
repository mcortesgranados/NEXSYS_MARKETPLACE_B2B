package com.nexsys.marketplace.pricing.domain;

import com.nexsys.marketplace.shared.domain.Money;

import java.util.List;

/**
 * Resultado de redondear lineas (WF-18, 05 §4.1): las lineas a la unidad menor, el total redondeado y el
 * ajuste de redondeo (diferencia entre el total directo y la suma de lineas redondeadas) que se asigno a
 * la linea de mayor importe.
 */
public record RoundedLines(List<Money> lines, Money total, Money roundingAdjustment, int adjustedLineIndex) {
}
