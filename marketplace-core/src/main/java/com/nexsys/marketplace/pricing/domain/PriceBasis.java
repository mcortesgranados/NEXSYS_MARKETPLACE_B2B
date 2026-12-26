package com.nexsys.marketplace.pricing.domain;

/** Base de calculo del precio de lista (WF-15, 02 §4.3 / 05 §4.2 paso 2). */
public enum PriceBasis {
    /** Precio por unidad: base = listPrice x cantidad. */
    PER_UNIT,
    /** Precio por asiento y mes: base = listPrice x cantidad (asientos) x termMonths. */
    PER_SEAT,
    /** Precio del termino completo: base = listPrice x cantidad (sin multiplicar por meses). */
    PER_TERM
}
