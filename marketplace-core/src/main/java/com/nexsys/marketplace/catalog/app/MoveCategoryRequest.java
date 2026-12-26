package com.nexsys.marketplace.catalog.app;

import java.util.UUID;

/** Mueve una categoria bajo otro padre (WF-09); {@code parentId} nulo la deja en la raiz. */
public record MoveCategoryRequest(UUID parentId) {
}
