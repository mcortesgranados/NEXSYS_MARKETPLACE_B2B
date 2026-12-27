package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.Quote;
import com.nexsys.marketplace.ordering.domain.QuoteRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface QuoteJpaRepository extends JpaRepository<Quote, UUID>, QuoteRepository {

    @Override
    @Query("select coalesce(max(q.number), 0) + 1 from Quote q where q.tenantId = :tenantId")
    Integer nextNumber(@Param("tenantId") UUID tenantId);
}
