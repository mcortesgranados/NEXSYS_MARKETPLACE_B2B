package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.InventoryNode;
import com.nexsys.marketplace.inventory.domain.StockItem;
import com.nexsys.marketplace.inventory.domain.StockItemRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/** Spring Data implementa {@link StockItemRepository}; la reserva es un UPDATE condicional sin lectura previa. */
public interface StockItemJpaRepository extends JpaRepository<StockItem, UUID>, StockItemRepository {

    @Override
    default List<UUID> candidateNodes(UUID tenantId, UUID skuId) {
        return candidateNodesByStatus(tenantId, skuId, InventoryNode.NodeStatus.ACTIVE);
    }

    @Query("""
            select si.nodeId from StockItem si, InventoryNode n
            where n.id = si.nodeId and n.tenantId = si.tenantId
              and si.tenantId = :tenantId and si.skuId = :skuId and n.status = :status
            order by n.priority asc, si.nodeId asc
            """)
    List<UUID> candidateNodesByStatus(@Param("tenantId") UUID tenantId, @Param("skuId") UUID skuId,
                                      @Param("status") InventoryNode.NodeStatus status);
    @Override
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update stock_item
               set reserved = reserved + :quantity, version = version + 1, updated_at = now()
             where tenant_id = :tenantId and node_id = :nodeId and sku_id = :skuId
               and on_hand - reserved - allocated - safety_stock >= :quantity
            """, nativeQuery = true)
    int tryReserve(@Param("tenantId") UUID tenantId, @Param("nodeId") UUID nodeId, @Param("skuId") UUID skuId,
                   @Param("quantity") int quantity);

    @Override
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update stock_item
               set reserved = reserved - :quantity, allocated = allocated + :quantity,
                   version = version + 1, updated_at = now()
             where tenant_id = :tenantId and node_id = :nodeId and sku_id = :skuId and reserved >= :quantity
            """, nativeQuery = true)
    int confirmReserved(@Param("tenantId") UUID tenantId, @Param("nodeId") UUID nodeId, @Param("skuId") UUID skuId,
                        @Param("quantity") int quantity);

    @Override
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update stock_item
               set reserved = reserved - :quantity, version = version + 1, updated_at = now()
             where tenant_id = :tenantId and node_id = :nodeId and sku_id = :skuId and reserved >= :quantity
            """, nativeQuery = true)
    int releaseReserved(@Param("tenantId") UUID tenantId, @Param("nodeId") UUID nodeId, @Param("skuId") UUID skuId,
                        @Param("quantity") int quantity);

    @Override
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update stock_item
               set allocated = allocated - :quantity, version = version + 1, updated_at = now()
             where tenant_id = :tenantId and node_id = :nodeId and sku_id = :skuId and allocated >= :quantity
            """, nativeQuery = true)
    int releaseAllocated(@Param("tenantId") UUID tenantId, @Param("nodeId") UUID nodeId, @Param("skuId") UUID skuId,
                         @Param("quantity") int quantity);

    @Override
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update stock_item
               set on_hand = on_hand - :quantity, allocated = allocated - :quantity,
                   version = version + 1, updated_at = now()
             where tenant_id = :tenantId and node_id = :nodeId and sku_id = :skuId
               and allocated >= :quantity and on_hand >= :quantity
            """, nativeQuery = true)
    int consumeAllocated(@Param("tenantId") UUID tenantId, @Param("nodeId") UUID nodeId, @Param("skuId") UUID skuId,
                         @Param("quantity") int quantity);
}
