package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** Linea de un envio: linea de la orden y los seriales que la cubren (uno por unidad). */
public record ShipmentLineRequest(
        @NotNull UUID orderLineId,
        @NotEmpty List<@NotNull UUID> serialIds
) {
}
