package com.nexsys.marketplace.identity.app;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Alta de un usuario en el tenant de la solicitud (WF-12). El tenant nunca viaja en el cuerpo. */
public record InviteUserRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(max = 160) String displayName,
        @Size(max = 200) String idpSubject) {
}
