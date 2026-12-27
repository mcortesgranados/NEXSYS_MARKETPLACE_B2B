package com.nexsys.marketplace.inventory.api;

import com.nexsys.marketplace.inventory.app.AvailabilityResponse;
import com.nexsys.marketplace.inventory.app.AvailabilityService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Fachada publica de disponibilidad para otros contextos (WF-22): vacia si no hay observacion. */
@Component
public class InventoryAvailabilityFacade {

    private final AvailabilityService availability;

    public InventoryAvailabilityFacade(AvailabilityService availability) {
        this.availability = availability;
    }

    public Optional<AvailabilitySnapshot> availability(UUID skuId) {
        return availability.find(skuId).map(response -> new AvailabilitySnapshot(skuId, response.atp(),
                response.leadTimeDays(), Instant.parse(response.observedAt()), response.source(),
                response.backorderAllowed()));
    }
}
