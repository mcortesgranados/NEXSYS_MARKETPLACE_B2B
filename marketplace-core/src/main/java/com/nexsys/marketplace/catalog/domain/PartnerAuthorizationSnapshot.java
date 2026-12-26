package com.nexsys.marketplace.catalog.domain;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Fila de {@code manufacturer_authorization} (WF-05) vista por el catalogo (WF-11): fabricante, estado,
 * territorio y segmento concedidos (con {@code *} como comodin) y vigencia con extremos inclusivos.
 */
public record PartnerAuthorizationSnapshot(
        UUID manufacturerId,
        String status,
        String territory,
        String segment,
        LocalDate validFrom,
        LocalDate validTo) {
}
