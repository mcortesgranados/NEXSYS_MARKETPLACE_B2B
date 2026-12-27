package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.InventoryNode;

import java.util.UUID;

public record InventoryNodeResponse(UUID id, String code, String name, String type, String country, int priority,
                                    String status) {

    public static InventoryNodeResponse from(InventoryNode node) {
        return new InventoryNodeResponse(node.getId(), node.getCode(), node.getName(), node.getType().name(),
                node.getCountry(), node.getPriority(), node.getStatus().name());
    }
}
