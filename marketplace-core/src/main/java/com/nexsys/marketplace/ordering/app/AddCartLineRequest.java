package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AddCartLineRequest(@NotNull UUID skuId, @Min(1) int quantity, @Min(1) Integer termMonths) {
}
