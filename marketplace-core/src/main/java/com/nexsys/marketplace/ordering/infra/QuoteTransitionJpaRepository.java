package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.QuoteTransition;
import com.nexsys.marketplace.ordering.domain.QuoteTransitionRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface QuoteTransitionJpaRepository extends JpaRepository<QuoteTransition, UUID>, QuoteTransitionRepository {
}
