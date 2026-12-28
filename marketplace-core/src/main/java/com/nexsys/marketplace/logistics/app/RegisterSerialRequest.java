package com.nexsys.marketplace.logistics.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Alta de un serial en bodega (WF-38): numero unico por tenant, SKU y almacen opcional. */
public record RegisterSerialRequest(
        @NotNull UUID skuId,
        @NotBlank @Size(max = 120) String serialNumber,
        UUID warehouseId
) {
}
