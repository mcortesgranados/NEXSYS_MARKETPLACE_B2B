package com.nexsys.marketplace.inventory.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Observacion de disponibilidad (WF-21): ATP, lead time, backorder y fuente; observedAt lo pone el reloj. */
public record ObservePromiseRequest(
        @NotNull UUID nodeId,
        @NotNull UUID skuId,
        @Min(0) int atp,
        @Min(0) int leadTimeDays,
        boolean backorderAllowed,
        @NotBlank @Size(max = 32) String source) {
}
