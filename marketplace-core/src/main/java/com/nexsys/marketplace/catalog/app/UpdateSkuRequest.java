package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.LicenseType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * Edicion de un SKU (WF-10). {@code attributes} nulo conserva los atributos actuales; un mapa (aunque sea
 * vacio) los reemplaza. {@code version} es la version leida por el cliente: si no coincide con la vigente
 * responde {@code 409 CONCURRENT_MODIFICATION}.
 */
public record UpdateSkuRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 16) String uom,
        @Size(max = 32) String taxCategory,
        LicenseType licenseType,
        Integer termMonths,
        Map<String, Object> attributes,
        Long version) {
}
