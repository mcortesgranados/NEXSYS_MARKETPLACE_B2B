package com.nexsys.marketplace.logistics.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Comando de creacion de un envio (WF-38). Cada linea declara los seriales despachados de una linea
 * de orden: el envio es la unidad serializada, asi que una cantidad N viaja como N lineas con su
 * serial. Las lineas sin serial no se pueden despachar ({@code 409 SERIAL_NOT_ASSIGNED}).
 */
public record CreateShipmentRequest(
        @NotNull UUID orderId,
        @NotBlank @Size(max = 120) String carrier,
        @Size(max = 120) String trackingNumber,
        @NotEmpty @Valid List<ShipmentLineRequest> lines
) {
}
