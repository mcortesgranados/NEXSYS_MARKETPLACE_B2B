package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.Size;

/** Motivo del bloqueo del partner (WF-07); queda en el payload del evento PartnerBlocked. */
public record BlockPartnerRequest(@Size(max = 300) String reason) {
}

