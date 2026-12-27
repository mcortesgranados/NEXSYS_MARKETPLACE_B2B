package com.nexsys.marketplace.ordering.api;

import com.nexsys.marketplace.inventory.api.InventoryAvailabilityFacade;
import com.nexsys.marketplace.ordering.domain.AvailabilitySnapshot;
import com.nexsys.marketplace.ordering.domain.CartAvailabilityPort;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** Adaptador de {@link CartAvailabilityPort} sobre {@code inventory.api.InventoryAvailabilityFacade} (WF-22). */
@Component
public class CartAvailabilityAdapter implements CartAvailabilityPort {

    private final InventoryAvailabilityFacade availability;

    public CartAvailabilityAdapter(InventoryAvailabilityFacade availability) {
        this.availability = availability;
    }

    @Override
    public Optional<AvailabilitySnapshot> availability(UUID skuId) {
        return availability.availability(skuId).map(snapshot -> new AvailabilitySnapshot(snapshot.skuId(),
                snapshot.atp(), snapshot.leadTimeDays(), snapshot.observedAt(), snapshot.source(),
                snapshot.backorderAllowed()));
    }
}
