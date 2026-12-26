package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.ManufacturerProgram;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ManufacturerProgramJpaRepository extends JpaRepository<ManufacturerProgram, UUID> {

    List<ManufacturerProgram> findByManufacturerIdOrderByCodeAsc(UUID manufacturerId);
}
