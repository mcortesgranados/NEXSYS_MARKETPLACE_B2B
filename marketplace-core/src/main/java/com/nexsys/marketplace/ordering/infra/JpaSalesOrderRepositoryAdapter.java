package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import com.nexsys.marketplace.ordering.domain.SalesOrderRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSalesOrderRepositoryAdapter implements SalesOrderRepository {

    private final SalesOrderJpaRepository jpa;

    public JpaSalesOrderRepositoryAdapter(SalesOrderJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<SalesOrder> findById(UUID id) {
        return jpa.findById(id);
    }

    @Override
    public SalesOrder save(SalesOrder order) {
        return jpa.save(order);
    }
}
