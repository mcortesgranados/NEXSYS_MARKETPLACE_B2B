package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.ProductType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Alta de un producto en {@code DRAFT} (WF-10). */
public record CreateProductRequest(
        @NotNull UUID catalogId,
        @NotNull UUID manufacturerId,
        UUID categoryId,
        @NotNull ProductType type,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description) {
}
