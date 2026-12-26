package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.LicenseType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

/** Alta de un SKU en un producto (WF-10): atributos del catalogo como mapa {@code code -> valor}. */
public record AddSkuRequest(
        @NotBlank @Size(max = 64) String skuCode,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 16) String uom,
        @Size(max = 32) String taxCategory,
        LicenseType licenseType,
        Integer termMonths,
        Map<String, Object> attributes) {
}
