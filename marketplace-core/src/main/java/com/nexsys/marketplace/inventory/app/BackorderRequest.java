package com.nexsys.marketplace.inventory.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Alta de backorder (WF-21): solo si la disponibilidad observada del SKU lo permite. */
public record BackorderRequest(
        @NotNull UUID orderId,
        @NotNull UUID orderLineId,
        @NotNull UUID skuId,
        @Min(1) int quantity,
        @Size(max = 200) String reason) {
}
