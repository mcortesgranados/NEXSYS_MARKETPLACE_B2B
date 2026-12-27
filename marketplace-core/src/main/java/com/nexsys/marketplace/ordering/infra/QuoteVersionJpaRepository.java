package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.QuoteVersion;
import com.nexsys.marketplace.ordering.domain.QuoteVersionRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface QuoteVersionJpaRepository extends JpaRepository<QuoteVersion, UUID>, QuoteVersionRepository {

    @Override
    default Optional<QuoteVersion> findLatest(UUID tenantId, UUID quoteId) {
        return findFirstByTenantIdAndQuoteIdOrderByVersionNumberDesc(tenantId, quoteId);
    }

    Optional<QuoteVersion> findFirstByTenantIdAndQuoteIdOrderByVersionNumberDesc(UUID tenantId, UUID quoteId);
}
