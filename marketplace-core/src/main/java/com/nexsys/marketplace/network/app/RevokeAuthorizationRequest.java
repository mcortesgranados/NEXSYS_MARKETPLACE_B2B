package com.nexsys.marketplace.network.app;

import jakarta.validation.constraints.Size;

/** Motivo de la revocacion de una autorizacion (WF-05); el motivo es opcional pero queda en la auditoria. */
public record RevokeAuthorizationRequest(@Size(max = 300) String reason) {
}
