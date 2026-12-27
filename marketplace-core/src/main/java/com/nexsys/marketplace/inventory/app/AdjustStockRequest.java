package com.nexsys.marketplace.inventory.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Ajuste de stock (WF-19): delta con signo distinto de cero y motivo obligatorio. */
public record AdjustStockRequest(
        @NotNull UUID nodeId,
        @NotNull UUID skuId,
        @NotNull Integer delta,
        @NotBlank @Size(max = 200) String reason,
        @Size(max = 32) String referenceType,
        UUID referenceId) {
}
