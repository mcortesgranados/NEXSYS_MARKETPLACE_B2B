package com.nexsys.marketplace.network.app;

import com.nexsys.marketplace.network.domain.PartnerType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/** Alta de un partner con su perfil comercial y de credito (WF-07). */
public record RegisterPartnerRequest(
        @NotBlank @Size(max = 32) String code,
        @NotBlank @Size(max = 200) String legalName,
        @NotNull PartnerType type,
        @NotBlank @Size(max = 32) String tier,
        @NotNull BigDecimal creditLimit,
        @NotBlank @Size(min = 3, max = 3) String creditCurrency,
        UUID parentId,
        @Size(max = 16) String territory,
        @Size(max = 32) String segment,
        @Min(0) int paymentTerms) {
}

