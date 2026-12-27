package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.QuoteLine;
import com.nexsys.marketplace.ordering.domain.QuoteLineRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface QuoteLineJpaRepository extends JpaRepository<QuoteLine, UUID>, QuoteLineRepository {

    @Override
    default List<QuoteLine> saveLines(List<QuoteLine> lines) {
        return saveAll(lines);
    }
}
