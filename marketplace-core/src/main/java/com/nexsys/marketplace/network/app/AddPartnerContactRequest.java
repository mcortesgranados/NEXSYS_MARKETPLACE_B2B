package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Alta de un contacto de partner (WF-07). */
public record AddPartnerContactRequest(
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Email @Size(max = 200) String email,
        @Size(max = 40) String phone,
        @Size(max = 64) String role) {
}

