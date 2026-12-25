package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.SalesOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Detalle tecnico de persistencia de {@link SalesOrder}. */
public interface SalesOrderJpaRepository extends JpaRepository<SalesOrder, UUID> {
}
