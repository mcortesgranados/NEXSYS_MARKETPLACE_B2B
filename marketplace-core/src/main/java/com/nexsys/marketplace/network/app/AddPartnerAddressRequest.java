package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.AddressType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Alta de una direccion de partner (WF-07); una vez creada no se modifica (se crea otra). */
public record AddPartnerAddressRequest(
        @NotNull AddressType type,
        @NotBlank @Size(max = 200) String line1,
        @NotBlank @Size(max = 80) String city,
        @Size(max = 80) String region,
        @NotBlank @Size(min = 2, max = 2) String country,
        @Size(max = 16) String postalCode) {
}

