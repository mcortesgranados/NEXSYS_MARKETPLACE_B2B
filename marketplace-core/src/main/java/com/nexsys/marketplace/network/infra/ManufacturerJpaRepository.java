package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Manufacturer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ManufacturerJpaRepository extends JpaRepository<Manufacturer, UUID> {

    Optional<Manufacturer> findByCode(String code);

    boolean existsByCode(String code);
}
