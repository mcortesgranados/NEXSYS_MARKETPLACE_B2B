package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** POD de la entrega (WF-38): quien recibio y fecha; el comprobante es opcional. */
public record DeliverShipmentRequest(
        @NotBlank @Size(max = 160) String receivedBy,
        @Size(max = 500) String documentUrl,
        Instant deliveredAt
) {
}
