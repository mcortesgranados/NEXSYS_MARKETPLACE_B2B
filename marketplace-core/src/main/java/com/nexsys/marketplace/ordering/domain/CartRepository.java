package com.nexsys.marketplace.ordering.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartRepository {

    Cart save(Cart cart);

    Optional<Cart> findById(UUID id);

    Optional<Cart> findByTenantIdAndId(UUID tenantId, UUID id);

    List<Cart> findByTenantIdAndStatusAndExpiresAtBefore(UUID tenantId, CartStatus status, Instant now);
}
