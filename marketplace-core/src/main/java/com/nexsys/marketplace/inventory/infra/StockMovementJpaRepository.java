package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.StockMovement;
import com.nexsys.marketplace.inventory.domain.StockMovementRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface StockMovementJpaRepository extends JpaRepository<StockMovement, UUID>, StockMovementRepository {

    @Override
    @Query(value = """
            select coalesce(sum(quantity), 0) from stock_movement
             where tenant_id = :tenantId and stock_item_id = :stockItemId
               and movement_type in ('IN', 'OUT', 'ADJUST', 'RETURN')
            """, nativeQuery = true)
    long sumOnHandDelta(@Param("tenantId") UUID tenantId, @Param("stockItemId") UUID stockItemId);
}
