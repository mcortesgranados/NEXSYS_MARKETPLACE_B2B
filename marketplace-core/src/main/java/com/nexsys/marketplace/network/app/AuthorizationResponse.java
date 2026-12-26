package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.ManufacturerAuthorization;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Vista HTTP de una autorizacion de fabricante (WF-05). */
public record AuthorizationResponse(
        UUID id,
        UUID manufacturerId,
        UUID partnerId,
        String authorizationType,
        String territory,
        String segment,
        String status,
        LocalDate validFrom,
        LocalDate validTo,
        Instant createdAt,
        UUID createdBy,
        Instant revokedAt,
        String revokeReason) {

    public static AuthorizationResponse from(ManufacturerAuthorization authorization) {
        return new AuthorizationResponse(
                authorization.getId(),
                authorization.getManufacturerId(),
                authorization.getPartnerId(),
                authorization.getAuthorizationType().name(),
                authorization.getTerritory(),
                authorization.getSegment(),
                authorization.getStatus().name(),
                authorization.getValidFrom(),
                authorization.getValidTo(),
                authorization.getCreatedAt(),
                authorization.getCreatedBy(),
                authorization.getRevokedAt(),
                authorization.getRevokeReason());
    }
}
