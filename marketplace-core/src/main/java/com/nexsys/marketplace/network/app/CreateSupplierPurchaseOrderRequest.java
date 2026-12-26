package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Creacion de una orden a proveedor en DRAFT (WF-06). */
public record CreateSupplierPurchaseOrderRequest(
        UUID orderId,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull @DecimalMin("0.0") BigDecimal total,
        LocalDate requestedDate,
        @Size(max = 64) String externalRef) {
}

