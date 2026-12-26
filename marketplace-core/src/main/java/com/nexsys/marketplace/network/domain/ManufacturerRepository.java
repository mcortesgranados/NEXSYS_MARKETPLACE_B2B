package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de Fabricante (WF-05). */
public interface ManufacturerRepository {

    Manufacturer save(Manufacturer manufacturer);

    Optional<Manufacturer> findById(UUID id);

    boolean existsByCode(String code);
}
