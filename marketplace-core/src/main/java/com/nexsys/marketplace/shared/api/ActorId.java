package com.nexsys.marketplace.shared.api;

import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

/**
 * Actor de la solicitud autenticada (WF-12). Sale del {@code user_account.id} que el filtro de tenant
 * verifico contra el claim {@code sub} y {@code token_version}; ya no se lee de ninguna cabecera.
 * Sin autenticacion (trabajos internos, pruebas de dominio) se registra {@link #SYSTEM}.
 */
public final class ActorId {

    public static final UUID SYSTEM = new UUID(0L, 0L);

    private ActorId() {
    }

    public static UUID current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof MarketplaceAuthenticationToken token && token.userId() != null) {
            return token.userId();
        }
        return SYSTEM;
    }
}
