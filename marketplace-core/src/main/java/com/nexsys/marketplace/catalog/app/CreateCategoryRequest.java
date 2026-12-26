package com.nexsys.marketplace.catalog.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Alta de una categoria de catalogo (WF-09); {@code parentId} nulo crea una raiz. */
public record CreateCategoryRequest(
        @NotBlank @Size(max = 160) String name,
        UUID parentId) {
}
