package com.nexsys.marketplace.network.app;

/** Resultado de vencer los contratos activos con {@code validTo} anterior a hoy (WF-08). */
public record ExpireDueResponse(int expired, String today) {
}

