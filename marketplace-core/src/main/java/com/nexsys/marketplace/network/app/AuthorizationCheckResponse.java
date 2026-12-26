package com.nexsys.marketplace.network.app;

import java.time.LocalDate;
import java.util.UUID;

/** Resultado de la consulta de autorizacion (WF-05): 200 con authorized=true o 403 NOT_AUTHORIZED. */
public record AuthorizationCheckResponse(
        boolean authorized,
        UUID partnerId,
        UUID manufacturerId,
        String territory,
        String segment,
        LocalDate onDate) {
}
