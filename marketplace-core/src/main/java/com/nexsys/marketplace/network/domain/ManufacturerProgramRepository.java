package com.nexsys.marketplace.network.domain;

import java.util.List;
import java.util.UUID;

/** Puerto de persistencia de los programas de fabricante (WF-05). */
public interface ManufacturerProgramRepository {

    ManufacturerProgram save(ManufacturerProgram program);

    List<ManufacturerProgram> findByManufacturerId(UUID manufacturerId);
}
