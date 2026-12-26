package com.nexsys.marketplace.catalog.app;

import com.nexsys.marketplace.catalog.domain.EquivalenceType;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Declara que un SKU es equivalente (alternativa, mejora o accesorio) de otro (WF-10). */
public record AddEquivalenceRequest(@NotNull UUID equivalentSkuId, @NotNull EquivalenceType type) {
}
