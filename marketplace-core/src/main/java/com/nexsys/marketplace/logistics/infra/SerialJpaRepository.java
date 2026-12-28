package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Serial;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link Serial}; el indice unico parcial lo garantiza V17. */
public interface SerialJpaRepository extends JpaRepository<Serial, UUID> {

    Optional<Serial> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<Serial> findByTenantIdAndSerialNumber(UUID tenantId, String serialNumber);

    List<Serial> findByTenantIdAndSkuIdOrderBySerialNumberAsc(UUID tenantId, UUID skuId);

    List<Serial> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
