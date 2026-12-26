package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.Manufacturer;
import com.nexsys.marketplace.network.domain.ManufacturerRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link ManufacturerRepository} (WF-05). */
@Repository
public class JpaManufacturerRepositoryAdapter implements ManufacturerRepository {

    private final ManufacturerJpaRepository jpa;

    public JpaManufacturerRepositoryAdapter(ManufacturerJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Manufacturer save(Manufacturer manufacturer) {
        return jpa.saveAndFlush(manufacturer);
    }

    @Override
    public Optional<Manufacturer> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public boolean existsByCode(String code) {
        return jpa.existsByCode(code);
    }
}
