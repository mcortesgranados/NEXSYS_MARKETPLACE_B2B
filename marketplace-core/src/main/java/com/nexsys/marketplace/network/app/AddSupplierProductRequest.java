package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Alta de un producto de proveedor con su costo (WF-06). */
public record AddSupplierProductRequest(
        @NotBlank @Size(max = 64) String supplierSku,
        @NotBlank @Size(max = 200) String name,
        @NotNull @DecimalMin("0.0") BigDecimal unitCost,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @Min(0) int leadTimeDays,
        @Min(1) int minimumQuantity) {
}

