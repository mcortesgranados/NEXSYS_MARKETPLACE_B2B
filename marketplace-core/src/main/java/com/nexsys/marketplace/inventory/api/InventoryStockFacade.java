package com.nexsys.marketplace.inventory.api;

import com.nexsys.marketplace.inventory.app.InventoryService;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Fachada publica de stock para otros contextos (WF-39): la reposicion de un RMA con resolucion
 * {@code RESTOCK} entra por aqui y deja el movimiento {@code RETURN} en el libro.
 */
@Component
public class InventoryStockFacade {

    private final InventoryService inventory;

    public InventoryStockFacade(InventoryService inventory) {
        this.inventory = inventory;
    }

    public void returnStock(UUID nodeId, UUID skuId, int quantity, String reason, String referenceType,
                            UUID referenceId, UUID actorId) {
        inventory.receiveReturn(nodeId, skuId, quantity, reason, referenceType, referenceId, actorId);
    }
}
