package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.InventoryNode;
import com.nexsys.marketplace.inventory.domain.InventoryNodeRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Spring Data implementa el puerto de dominio {@link InventoryNodeRepository}. */
public interface InventoryNodeJpaRepository extends JpaRepository<InventoryNode, UUID>, InventoryNodeRepository {
}
