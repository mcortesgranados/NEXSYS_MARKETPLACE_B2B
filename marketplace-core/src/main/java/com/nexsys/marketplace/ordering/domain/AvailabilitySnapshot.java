package com.nexsys.marketplace.ordering.domain;

import java.time.Instant;
import java.util.UUID;

/** Foto de disponibilidad observada de un SKU (WF-22): siempre con {@code observedAt} y {@code source}. */
public record AvailabilitySnapshot(UUID skuId, int atp, int leadTimeDays, Instant observedAt, String source,
                                   boolean backorderAllowed) {
}
