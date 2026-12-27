package com.nexsys.marketplace.inventory.infra;

import com.nexsys.marketplace.inventory.domain.Backorder;
import com.nexsys.marketplace.inventory.domain.BackorderRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface BackorderJpaRepository extends JpaRepository<Backorder, UUID>, BackorderRepository {
}
