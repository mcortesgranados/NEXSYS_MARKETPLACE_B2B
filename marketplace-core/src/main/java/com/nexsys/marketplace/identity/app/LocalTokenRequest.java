package com.nexsys.marketplace.identity.app;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Solicitud del emisor de tokens local (solo modo {@code local}, demo y pruebas; WF-12). */
public record LocalTokenRequest(
        @NotBlank @Size(max = 200) String subject,
        @NotNull UUID tenantId,
        List<String> roles,
        @Min(1) Integer tokenVersion) {
}
