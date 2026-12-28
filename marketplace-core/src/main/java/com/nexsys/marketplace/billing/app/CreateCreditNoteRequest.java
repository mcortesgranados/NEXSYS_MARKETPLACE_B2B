package com.nexsys.marketplace.billing.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateCreditNoteRequest(
        @NotBlank @Size(max = 500) String reason,
        @NotNull @DecimalMin(value = "0.0001") BigDecimal amount
) {
}
