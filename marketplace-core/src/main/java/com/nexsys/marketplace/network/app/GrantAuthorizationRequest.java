package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.AuthorizationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Concesion de una autorizacion de fabricante a un partner (WF-05).
 *
 * @param territory codigo de territorio del partner o {@code *}
 * @param segment   segmento del partner o {@code *}
 */
public record GrantAuthorizationRequest(
        @NotNull UUID partnerId,
        @NotNull AuthorizationType authorizationType,
        @NotBlank @Size(max = 16) String territory,
        @NotBlank @Size(max = 32) String segment,
        @NotNull LocalDate validFrom,
        @NotNull LocalDate validTo) {
}
