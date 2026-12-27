package com.nexsys.marketplace.ordering.domain;

import java.util.List;
import java.util.UUID;

public interface QuoteTransitionRepository {

    QuoteTransition save(QuoteTransition transition);

    List<QuoteTransition> findByTenantIdAndQuoteIdOrderByOccurredAtAsc(UUID tenantId, UUID quoteId);
}
