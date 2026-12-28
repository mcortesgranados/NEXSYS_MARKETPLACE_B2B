package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.Size;

/** Motivo de cancelacion de un envio antes de salir de bodega (CREATED o PICKING). */
public record CancelShipmentRequest(
        @Size(max = 500) String reason
) {

    public static final CancelShipmentRequest EMPTY = new CancelShipmentRequest(null);
}
