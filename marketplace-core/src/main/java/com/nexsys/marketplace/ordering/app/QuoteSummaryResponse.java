package com.nexsys.marketplace.ordering.app;

import java.util.UUID;

/** Resumen de una cotizacion para el listado (FE-04): version vigente con su total y vigencia. */
public record QuoteSummaryResponse(UUID id, int number, UUID partnerId, String currency, String status,
                                   int currentVersion, String total, String validUntil, String createdAt) {
}
