package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

/** Registro de una certificacion de un partner en un fabricante (WF-05). */
public record RegisterCertificationRequest(
        @NotNull UUID partnerId,
        @NotBlank @Size(max = 64) String code,
        @NotNull LocalDate validFrom,
        @NotNull LocalDate validTo) {
}
