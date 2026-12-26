package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.ContractType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Alta (firma) de un contrato en DRAFT (WF-08). */
public record SignContractRequest(
        @NotNull UUID partnerId,
        @NotNull UUID manufacturerId,
        @NotBlank @Size(max = 32) String code,
        @NotNull ContractType type,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull LocalDate validFrom,
        @NotNull LocalDate validTo,
        @Min(0) int paymentTerms,
        @NotNull BigDecimal creditLimit,
        boolean autoRenew) {
}

