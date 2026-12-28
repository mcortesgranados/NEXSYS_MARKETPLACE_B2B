package com.nexsys.marketplace.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de {@link StockItem}. Las operaciones de reserva de WF-20 ({@code tryReserve}, {@code confirmReserved},
 * {@code releaseReserved}, {@code releaseAllocated}) son {@code UPDATE} condicionales en SQL nativo, sin lectura
 * previa: devuelven 1 si la fila cumplia la condicion y 0 si no habia ATP.
 */
public interface StockItemRepository {

    StockItem save(StockItem item);

    Optional<StockItem> findById(UUID id);

    Optional<StockItem> findByTenantIdAndNodeIdAndSkuId(UUID tenantId, UUID nodeId, UUID skuId);

    List<StockItem> findByTenantIdAndSkuIdOrderByNodeIdAsc(UUID tenantId, UUID skuId);

    List<StockItem> findByTenantId(UUID tenantId);

    /** Nodos ACTIVE con stock del SKU, por prioridad asc (nodos preferidos primero). */
    List<UUID> candidateNodes(UUID tenantId, UUID skuId);

    int tryReserve(UUID tenantId, UUID nodeId, UUID skuId, int quantity);

    int confirmReserved(UUID tenantId, UUID nodeId, UUID skuId, int quantity);

    int releaseReserved(UUID tenantId, UUID nodeId, UUID skuId, int quantity);

    int releaseAllocated(UUID tenantId, UUID nodeId, UUID skuId, int quantity);

    /**
     * Despacho (WF-38): saca del almacen la cantidad ya asignada a una reserva {@code CONFIRMED}
     * ({@code on_hand -= qty}, {@code allocated -= qty}). Devuelve 1 si la fila tenia allocated
     * suficiente y 0 si no.
     */
    int consumeAllocated(UUID tenantId, UUID nodeId, UUID skuId, int quantity);
}
