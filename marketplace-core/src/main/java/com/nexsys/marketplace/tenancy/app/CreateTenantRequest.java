package com.nexsys.marketplace.tenancy.app;

import com.nexsys.marketplace.tenancy.domain.TenantType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Comando de alta de tenant. Vive en la capa de aplicacion: la API lo recibe y la aplicacion lo ejecuta.
 */
public record CreateTenantRequest(
        @NotBlank
        @Size(min = 3, max = 32)
        @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{2,31}$")
        String code,

        @NotBlank
        @Size(max = 160)
        String name,

        @NotNull
        TenantType type,

        @NotBlank
        @Pattern(regexp = "^[A-Za-z]{3}$")
        String currency,

        @NotBlank
        @Size(max = 64)
        String timezone
) {
}
