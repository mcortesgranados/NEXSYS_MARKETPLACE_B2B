package com.nexsys.marketplace.ordering.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** Nueva version de cotizacion (WF-23): si {@code lines} es nulo se replica la version vigente. */
public record QuoteVersionRequest(List<@Valid Line> lines) {

    public record Line(@NotNull UUID skuId, @Min(1) int quantity, @Min(1) Integer termMonths) {
    }
}
