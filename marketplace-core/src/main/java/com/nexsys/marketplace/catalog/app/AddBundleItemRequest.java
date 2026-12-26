package com.nexsys.marketplace.catalog.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Agrega un SKU al bundle con su cantidad (WF-10). */
public record AddBundleItemRequest(@NotNull UUID skuId, @Min(1) int quantity) {
}
