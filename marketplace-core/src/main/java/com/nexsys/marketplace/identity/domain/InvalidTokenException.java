package com.nexsys.marketplace.identity.domain;

/**
 * El token es valido como JWT pero no autoriza una sesion en este momento: la identidad no existe en
 * el tenant, la cuenta no esta {@code ACTIVE} o el {@code token_version} fue revocado (WF-12). El
 * filtro de tenant la traduce a {@code 401 UNAUTHENTICATED}.
 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
