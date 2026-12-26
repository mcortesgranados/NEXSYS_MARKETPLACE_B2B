package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.Certification;

import java.time.LocalDate;
import java.util.UUID;

/** Vista HTTP de una certificacion (WF-05). */
public record CertificationResponse(
        UUID id,
        UUID manufacturerId,
        UUID partnerId,
        String code,
        String status,
        LocalDate validFrom,
        LocalDate validTo) {

    public static CertificationResponse from(Certification certification) {
        return new CertificationResponse(
                certification.getId(),
                certification.getManufacturerId(),
                certification.getPartnerId(),
                certification.getCode(),
                certification.getStatus().name(),
                certification.getValidFrom(),
                certification.getValidTo());
    }
}
