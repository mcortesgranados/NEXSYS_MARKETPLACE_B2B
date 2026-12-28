package com.nexsys.marketplace.billing.app;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.UUID;

public record IssueInvoiceRequest(
        @NotNull UUID orderId,
        LocalDate dueDate
) {
}
