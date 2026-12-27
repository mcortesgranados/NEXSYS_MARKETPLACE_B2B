package com.nexsys.marketplace.inventory.app;

import java.util.UUID;

/** Disponibilidad observada (WF-21): nunca se devuelve ATP sin {@code observedAt} y {@code source}. */
public record AvailabilityResponse(UUID skuId, int atp, int leadTimeDays, String observedAt, String source,
                                   boolean backorderAllowed) {
}
