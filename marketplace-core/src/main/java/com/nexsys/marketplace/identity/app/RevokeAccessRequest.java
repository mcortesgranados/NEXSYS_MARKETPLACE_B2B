package com.nexsys.marketplace.identity.app;

import jakarta.validation.constraints.Size;

/** Revocacion de acceso de un usuario: suspende la cuenta e invalida sus tokens (WF-12). */
public record RevokeAccessRequest(@Size(max = 400) String reason) {
}
