package com.nexsys.marketplace.inventory.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Entrada o salida de stock (WF-19): nodo, SKU, cantidad positiva y referencia opcional. */
public record StockMovementRequest(
        @NotNull UUID nodeId,
        @NotNull UUID skuId,
        @Min(1) int quantity,
        @Size(max = 200) String reason,
        @Size(max = 32) String referenceType,
        UUID referenceId) {
}
