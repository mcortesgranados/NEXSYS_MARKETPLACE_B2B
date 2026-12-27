package com.nexsys.marketplace.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link InventoryNode}; lo implementa Spring Data en {@code inventory.infra}. */
public interface InventoryNodeRepository {

    InventoryNode save(InventoryNode node);

    Optional<InventoryNode> findById(UUID id);

    Optional<InventoryNode> findByTenantIdAndCode(UUID tenantId, String code);

    List<InventoryNode> findByTenantIdOrderByPriorityAscCodeAsc(UUID tenantId);
}
