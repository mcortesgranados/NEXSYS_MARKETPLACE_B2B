package com.nexsys.marketplace.inventory.api;

import java.time.Instant;
import java.util.UUID;

/** Foto de disponibilidad observada que inventory expone a otros contextos (WF-22). */
public record AvailabilitySnapshot(UUID skuId, int atp, int leadTimeDays, Instant observedAt, String source,
                                   boolean backorderAllowed) {
}
