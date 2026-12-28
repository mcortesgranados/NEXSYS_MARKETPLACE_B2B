package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Solicitud de RMA sobre una linea ya entregada (WF-39). {@code creditAmount} es el importe que se
 * acreditara si la resolucion es {@code SCRAP} (sin reposicion); {@code stockNodeId} es el nodo donde
 * se repondra si la resolucion es {@code RESTOCK} (si falta, se usa el nodo de la reserva original).
 */
public record CreateRmaRequest(
        @NotNull UUID orderLineId,
        @Min(1) int quantity,
        @NotBlank @Size(max = 500) String reason,
        UUID serialId,
        UUID stockNodeId,
        @DecimalMin("0") BigDecimal creditAmount
) {
}
