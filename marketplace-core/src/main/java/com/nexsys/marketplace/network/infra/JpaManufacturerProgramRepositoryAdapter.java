package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ManufacturerProgram;
import com.nexsys.marketplace.network.domain.ManufacturerProgramRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/** Adaptador JPA de {@link ManufacturerProgramRepository} (WF-05). */
@Repository
public class JpaManufacturerProgramRepositoryAdapter implements ManufacturerProgramRepository {

    private final ManufacturerProgramJpaRepository jpa;

    public JpaManufacturerProgramRepositoryAdapter(ManufacturerProgramJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ManufacturerProgram save(ManufacturerProgram program) {
        return jpa.saveAndFlush(program);
    }

    @Override
    public List<ManufacturerProgram> findByManufacturerId(UUID manufacturerId) {
        return jpa.findByManufacturerIdOrderByCodeAsc(manufacturerId);
    }
}
