package com.nexsys.marketplace.ordering.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;
import java.util.UUID;

/**
 * Comando de creacion de orden. En este corte las lineas son explicitas (precio congelado desde el
 * cliente de la API interna); WF-25 las construira desde la version de cotizacion aceptada.
 */
public record CreateOrderRequest(
        @NotNull UUID partnerId,
        UUID endCustomerId,
        UUID quoteId,
        UUID quoteVersionId,
        UUID customerPoId,
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
        @NotEmpty @Valid List<OrderLineRequest> lines
) {
}
