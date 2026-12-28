package com.nexsys.marketplace.ordering.app;

import java.util.UUID;

/** Resumen de una orden para el listado (FE-05): estado, total congelado, credito y origen. */
public record OrderSummaryResponse(UUID id, UUID partnerId, String status, String currency, String total,
                                    String creditStatus, UUID quoteId, String createdAt) {
}
