package com.nexsys.marketplace.subscriptions.app;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Comando de creacion de suscripcion (WF-34). {@code unitPrice} es precio por asiento y por mes. */
public record CreateSubscriptionRequest(
        @NotNull UUID partnerId,
        UUID endCustomerId,
        @NotNull UUID skuId,
        @Min(1) int quantity,
        @Min(1) int termMonths,
        LocalDate startDate,
        Boolean autoRenew,
        @NotBlank @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
        @NotNull @DecimalMin("0") BigDecimal unitPrice,
        UUID priceCalculationId,
        @Size(max = 120) String manufacturerSubscriptionId
) {
}
