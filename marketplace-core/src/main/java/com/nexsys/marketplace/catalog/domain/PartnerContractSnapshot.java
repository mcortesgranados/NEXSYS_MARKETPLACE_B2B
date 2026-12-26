package com.nexsys.marketplace.catalog.domain;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Fila de {@code contract} (WF-08) vista por el catalogo (WF-11): fabricante, estado ({@code ACTIVE} u
 * otro) y vigencia con extremos inclusivos.
 */
public record PartnerContractSnapshot(UUID manufacturerId, String status, LocalDate validFrom, LocalDate validTo) {
}
