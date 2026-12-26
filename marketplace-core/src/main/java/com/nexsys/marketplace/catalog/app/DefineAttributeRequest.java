package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.AttributeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Definicion de un atributo de catalogo (WF-09). */
public record DefineAttributeRequest(
        @NotNull UUID catalogId,
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 160) String name,
        @NotNull AttributeType type,
        @Size(max = 32) String unit,
        boolean filterable) {
}
