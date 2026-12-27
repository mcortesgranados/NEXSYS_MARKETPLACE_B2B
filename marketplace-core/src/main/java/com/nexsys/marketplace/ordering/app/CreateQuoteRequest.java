package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateQuoteRequest(@NotNull UUID cartId) {
}
