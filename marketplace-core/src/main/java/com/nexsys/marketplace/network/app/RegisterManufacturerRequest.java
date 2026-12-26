package com.nexsys.marketplace.network.app;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * Alta de un fabricante con sus programas opcionales (WF-05).
 *
 * @param code      codigo unico global [A-Z0-9_-] de 3 a 32 caracteres
 * @param country   codigo ISO de dos letras
 * @param programs  programas del fabricante (puede ser null o vacio)
 */
public record RegisterManufacturerRequest(
        @NotBlank @Size(max = 32) String code,
        @NotBlank @Size(max = 200) String legalName,
        @Size(max = 120) String brandName,
        @NotBlank @Size(min = 2, max = 2) String country,
        @Size(max = 200) String website,
        @Valid List<ProgramRequest> programs) {

    /** Programa del fabricante dentro del alta (code, name, tier y vigencia). */
    public record ProgramRequest(
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 32) String tier,
            LocalDate validFrom,
            LocalDate validTo) {
    }
}
