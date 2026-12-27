package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.AvailabilityPromise;
import com.nexsys.marketplace.inventory.domain.AvailabilityPromiseRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AvailabilityPromiseJpaRepository extends JpaRepository<AvailabilityPromise, UUID>,
        AvailabilityPromiseRepository {
}
