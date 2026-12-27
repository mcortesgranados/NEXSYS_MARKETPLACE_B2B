package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto hacia inventario (WF-22): disponibilidad observada del SKU; vacio si no hay observacion. */
public interface CartAvailabilityPort {

    Optional<AvailabilitySnapshot> availability(UUID skuId);
}
