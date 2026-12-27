package com.nexsys.marketplace.ordering.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartLineRepository {

    CartLine save(CartLine line);

    void delete(CartLine line);

    Optional<CartLine> findById(UUID id);

    List<CartLine> findByTenantIdAndCartIdOrderByCreatedAtAsc(UUID tenantId, UUID cartId);

    Optional<CartLine> findByTenantIdAndCartIdAndSkuIdAndTermMonths(UUID tenantId, UUID cartId, UUID skuId,
                                                                     Integer termMonths);
}
