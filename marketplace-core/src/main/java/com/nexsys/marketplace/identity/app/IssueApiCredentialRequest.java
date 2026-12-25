package com.nexsys.marketplace.identity.app;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Emision de una credencial de API (WF-12): scopes minimos y vencimiento opcional. */
public record IssueApiCredentialRequest(
        @NotBlank @Size(max = 120) String name,
        List<String> scopes,
        Instant expiresAt) {
}
