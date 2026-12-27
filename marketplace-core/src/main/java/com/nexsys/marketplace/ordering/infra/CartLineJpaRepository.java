package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.CartLine;
import com.nexsys.marketplace.ordering.domain.CartLineRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CartLineJpaRepository extends JpaRepository<CartLine, UUID>, CartLineRepository {
}
