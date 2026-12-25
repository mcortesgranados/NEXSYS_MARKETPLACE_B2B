package com.nexsys.marketplace.identity.app;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Respuesta de emision o rotacion de una credencial de API (WF-12). {@code secret} es el unico momento
 * en que el secreto en claro existe fuera del cliente; despues solo se guarda su hash.
 */
public record IssuedApiCredentialResponse(
        UUID id,
        String clientId,
        String name,
        List<String> scopes,
        Instant expiresAt,
        String secret,
        Instant previousSecretValidUntil) {
}
