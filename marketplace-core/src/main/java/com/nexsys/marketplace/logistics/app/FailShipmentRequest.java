package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.Size;

/** Novedad logistica que pasa el envio a FAILED (desde SHIPPED o IN_TRANSIT). */
public record FailShipmentRequest(
        @Size(max = 300) String reason
) {
}
