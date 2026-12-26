package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Alta de un cliente final colgado de un partner reseller del tenant (WF-07). */
public record RegisterEndCustomerRequest(
        @NotNull UUID resellerId,
        @NotBlank @Size(max = 200) String legalName,
        @Size(max = 32) String taxId,
        @Size(max = 32) String segment,
        @Size(min = 2, max = 2) String country) {
}

