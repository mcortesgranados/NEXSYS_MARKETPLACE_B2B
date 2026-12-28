package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.Size;

/** Descripcion opcional del paso a IN_TRANSIT (la aporta el transportista). */
public record TransitShipmentRequest(
        @Size(max = 300) String description
) {

    public static final TransitShipmentRequest EMPTY = new TransitShipmentRequest(null);
}
