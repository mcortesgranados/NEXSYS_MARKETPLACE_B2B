package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.Category;

import java.time.Instant;
import java.util.UUID;

/** Vista HTTP de una categoria con su {@code path} materializado (WF-09). */
public record CategoryResponse(UUID id, UUID catalogId, UUID parentId, String name, String path, String status,
                               Instant createdAt) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getCatalogId(), category.getParentId(),
                category.getName(), category.getPath(), category.getStatus().name(), category.getCreatedAt());
    }
}
