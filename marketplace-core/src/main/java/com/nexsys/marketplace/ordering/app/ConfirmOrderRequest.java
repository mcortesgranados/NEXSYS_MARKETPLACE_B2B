package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.Size;

/**
 * Opciones de confirmacion. {@code backorderAuthorized} permite confirmar lineas sin disponibilidad
 * como {@code BACKORDER}; {@code reason} queda en el historial.
 */
public record ConfirmOrderRequest(
        boolean backorderAuthorized,
        @Size(max = 500) String reason
) {

    public static final ConfirmOrderRequest DEFAULT = new ConfirmOrderRequest(false, null);
}
