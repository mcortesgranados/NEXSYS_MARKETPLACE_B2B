package com.nexsys.marketplace.ordering.app;

import jakarta.validation.constraints.Size;

public record QuoteDecisionRequest(@Size(max = 300) String reason) {
}
