package com.nexsys.marketplace.logistics.app;

import com.nexsys.marketplace.logistics.domain.RmaResolution;
import jakarta.validation.constraints.NotNull;

/** Recepcion de la mercancia devuelta (WF-39): reponer stock (RESTOCK) o dar de baja y acreditar (SCRAP). */
public record ReceiveRmaRequest(
        @NotNull RmaResolution resolution
) {
}
