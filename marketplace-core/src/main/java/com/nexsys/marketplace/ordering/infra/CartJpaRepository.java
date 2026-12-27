package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.Cart;
import com.nexsys.marketplace.ordering.domain.CartRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CartJpaRepository extends JpaRepository<Cart, UUID>, CartRepository {
}
