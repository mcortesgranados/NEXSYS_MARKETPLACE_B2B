package com.nexsys.marketplace.inventory.app;

import com.nexsys.marketplace.inventory.domain.InventoryNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterNodeRequest(
        @NotBlank @Size(max = 32) String code,
        @NotBlank @Size(max = 120) String name,
        @NotNull InventoryNode.NodeType type,
        @Size(min = 2, max = 2) String country,
        @Min(0) int priority) {
}
