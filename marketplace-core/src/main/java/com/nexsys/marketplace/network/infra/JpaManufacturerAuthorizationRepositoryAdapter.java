package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.AuthorizationStatus;
import com.nexsys.marketplace.network.domain.AuthorizationType;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorization;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorizationRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador JPA de {@link ManufacturerAuthorizationRepository} (WF-05). Las consultas por partner y
 * fabricante se apoyan en la RLS de {@code manufacturer_authorization} para el tenant; las escrituras y
 * la revocacion filtran ademas por el tenant del contexto.
 */
@Repository
public class JpaManufacturerAuthorizationRepositoryAdapter implements ManufacturerAuthorizationRepository {

    private final ManufacturerAuthorizationJpaRepository jpa;

    public JpaManufacturerAuthorizationRepositoryAdapter(ManufacturerAuthorizationJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public ManufacturerAuthorization save(ManufacturerAuthorization authorization) {
        return jpa.saveAndFlush(authorization);
    }

    @Override
    public Optional<ManufacturerAuthorization> findById(UUID tenantId, UUID id) {
        return jpa.findByTenantIdAndId(tenantId, id);
    }

    @Override
    public List<ManufacturerAuthorization> findByPartnerAndManufacturer(UUID partnerId, UUID manufacturerId) {
        return jpa.findByPartnerIdAndManufacturerIdOrderByValidFromDesc(partnerId, manufacturerId);
    }

    @Override
    public List<ManufacturerAuthorization> findByManufacturer(UUID manufacturerId, UUID partnerId) {
        return partnerId == null
                ? jpa.findByManufacturerIdOrderByValidFromDesc(manufacturerId)
                : jpa.findByManufacturerIdAndPartnerIdOrderByValidFromDesc(manufacturerId, partnerId);
    }

    @Override
    public boolean existsActiveDuplicate(UUID tenantId, UUID manufacturerId, UUID partnerId, AuthorizationType type,
                                         String territory, String segment) {
        return jpa.existsByTenantIdAndManufacturerIdAndPartnerIdAndAuthorizationTypeAndTerritoryAndSegmentAndStatus(
                tenantId, manufacturerId, partnerId, type, territory, segment, AuthorizationStatus.ACTIVE);
    }
}
