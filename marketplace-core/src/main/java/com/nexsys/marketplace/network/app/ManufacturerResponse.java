package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Manufacturer;
import com.nexsys.marketplace.network.domain.ManufacturerProgram;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Vista HTTP de un fabricante con sus programas (WF-05). */
public record ManufacturerResponse(
        UUID id,
        String code,
        String legalName,
        String brandName,
        String status,
        String country,
        String website,
        Instant createdAt,
        List<ProgramResponse> programs) {

    public record ProgramResponse(UUID id, String code, String name, String tier, LocalDate validFrom, LocalDate validTo) {

        static ProgramResponse from(ManufacturerProgram program) {
            return new ProgramResponse(program.getId(), program.getCode(), program.getName(), program.getTier(),
                    program.getValidFrom(), program.getValidTo());
        }
    }

    public static ManufacturerResponse from(Manufacturer manufacturer, List<ManufacturerProgram> programs) {
        return new ManufacturerResponse(
                manufacturer.getId(),
                manufacturer.getCode(),
                manufacturer.getLegalName(),
                manufacturer.getBrandName(),
                manufacturer.getStatus().name(),
                manufacturer.getCountry(),
                manufacturer.getWebsite(),
                manufacturer.getCreatedAt(),
                programs.stream().map(ProgramResponse::from).toList());
    }
}
