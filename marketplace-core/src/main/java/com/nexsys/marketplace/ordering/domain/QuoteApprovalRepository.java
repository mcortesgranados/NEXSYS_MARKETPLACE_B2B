package com.nexsys.marketplace.ordering.domain;

import java.util.Optional;
import java.util.UUID;

public interface QuoteApprovalRepository {

    QuoteApproval save(QuoteApproval approval);

    Optional<QuoteApproval> findByTenantIdAndVersionId(UUID tenantId, UUID versionId);
}
