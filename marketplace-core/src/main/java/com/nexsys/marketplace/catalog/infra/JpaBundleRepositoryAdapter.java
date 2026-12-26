package com.nexsys.marketplace.catalog.infra;

import com.nexsys.marketplace.catalog.domain.Bundle;
import com.nexsys.marketplace.catalog.domain.BundleEdge;
import com.nexsys.marketplace.catalog.domain.BundleRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adaptador JPA de {@link BundleRepository} (WF-10). */
@Repository
public class JpaBundleRepositoryAdapter implements BundleRepository {

    private final BundleJpaRepository bundles;
    private final BundleItemJpaRepository items;

    public JpaBundleRepositoryAdapter(BundleJpaRepository bundles, BundleItemJpaRepository items) {
        this.bundles = bundles;
        this.items = items;
    }

    @Override
    public Bundle save(Bundle bundle) {
        return bundles.saveAndFlush(bundle);
    }

    @Override
    public Optional<Bundle> findById(UUID tenantId, UUID id) {
        return bundles.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<Bundle> findByProductId(UUID tenantId, UUID productId) {
        return bundles.findByTenantIdAndProductIdOrderByNameAsc(tenantId, productId);
    }

    @Override
    public List<BundleEdge> edges(UUID tenantId) {
        return items.edges(tenantId);
    }
}
