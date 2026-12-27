package com.nexsys.marketplace.ordering.domain;

import java.util.List;
import java.util.UUID;

public interface QuoteLineRepository {

    List<QuoteLine> saveLines(List<QuoteLine> lines);

    List<QuoteLine> findByTenantIdAndQuoteVersionId(UUID tenantId, UUID quoteVersionId);
}
