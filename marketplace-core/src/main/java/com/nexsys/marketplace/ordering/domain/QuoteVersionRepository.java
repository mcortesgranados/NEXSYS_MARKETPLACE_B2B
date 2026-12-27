package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

public interface QuoteVersionRepository {

    QuoteVersion save(QuoteVersion version);

    Optional<QuoteVersion> findById(UUID id);

    Optional<QuoteVersion> findByTenantIdAndQuoteIdAndVersionNumber(UUID tenantId, UUID quoteId, int versionNumber);

    Optional<QuoteVersion> findLatest(UUID tenantId, UUID quoteId);
}
