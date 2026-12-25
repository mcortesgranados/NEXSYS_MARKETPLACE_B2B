package com.nexsys.marketplace.identity.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de persistencia de {@link UserAccount} (WF-12). Todas las busquedas llevan {@code tenantId}
 * explicito ademas de la RLS: defensa en profundidad y comportamiento identico en H2 (sin RLS).
 */
public interface UserAccountRepository {

    UserAccount save(UserAccount user);

    Optional<UserAccount> findById(UUID tenantId, UUID id);

    Optional<UserAccount> findBySubject(UUID tenantId, String idpSubject);

    boolean existsByEmail(UUID tenantId, String email);
}
