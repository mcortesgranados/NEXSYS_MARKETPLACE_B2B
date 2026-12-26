package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.SupplierType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Alta de un proveedor del tenant (WF-06). */
public record RegisterSupplierRequest(
        @NotBlank @Size(max = 32) String code,
        @NotBlank @Size(max = 200) String legalName,
        @NotNull SupplierType type,
        @Size(min = 2, max = 2) String country,
        @Size(max = 32) String taxId) {
}

