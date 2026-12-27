package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.QuoteApproval;
import com.nexsys.marketplace.ordering.domain.QuoteApprovalRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface QuoteApprovalJpaRepository extends JpaRepository<QuoteApproval, UUID>, QuoteApprovalRepository {
}
