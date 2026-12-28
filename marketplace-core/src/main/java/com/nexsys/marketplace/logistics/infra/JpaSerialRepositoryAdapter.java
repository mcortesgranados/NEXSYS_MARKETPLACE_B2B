package com.nexsys.marketplace.logistics.infra;

import com.nexsys.marketplace.logistics.domain.Serial;
import com.nexsys.marketplace.logistics.domain.SerialRepository;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JpaSerialRepositoryAdapter implements SerialRepository {

    private final SerialJpaRepository jpa;

    public JpaSerialRepositoryAdapter(SerialJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Serial> findById(UUID id) {
        return jpa.findByTenantIdAndId(TenantContextHolder.require(), id);
    }

    @Override
    public Optional<Serial> findBySerialNumber(String serialNumber) {
        return jpa.findByTenantIdAndSerialNumber(TenantContextHolder.require(), serialNumber);
    }

    @Override
    public List<Serial> findBySkuId(UUID skuId) {
        return jpa.findByTenantIdAndSkuIdOrderBySerialNumberAsc(TenantContextHolder.require(), skuId);
    }

    @Override
    public List<Serial> findByTenantIdOrderByCreatedAtDesc(UUID tenantId) {
        return jpa.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    @Override
    public Serial save(Serial serial) {
        return jpa.save(serial);
    }

    @Override
    public List<Serial> saveAllAndFlush(List<Serial> serials) {
        List<Serial> saved = jpa.saveAll(serials);
        jpa.flush();
        return saved;
    }
}
