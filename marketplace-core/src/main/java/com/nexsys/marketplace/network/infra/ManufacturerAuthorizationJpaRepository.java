package com.nexsys.marketplace.network.infra;

import com.nexsys.marketplace.network.domain.AuthorizationStatus;
import com.nexsys.marketplace.network.domain.AuthorizationType;
import com.nexsys.marketplace.network.domain.ManufacturerAuthorization;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ManufacturerAuthorizationJpaRepository extends JpaRepository<ManufacturerAuthorization, UUID> {

    List<ManufacturerAuthorization> findByPartnerIdAndManufacturerIdOrderByValidFromDesc(UUID partnerId,
                                                                                        UUID manufacturerId);

    List<ManufacturerAuthorization> findByManufacturerIdOrderByValidFromDesc(UUID manufacturerId);

    List<ManufacturerAuthorization> findByManufacturerIdAndPartnerIdOrderByValidFromDesc(UUID manufacturerId,
                                                                                         UUID partnerId);

    Optional<ManufacturerAuthorization> findByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndManufacturerIdAndPartnerIdAndAuthorizationTypeAndTerritoryAndSegmentAndStatus(
            UUID tenantId, UUID manufacturerId, UUID partnerId, AuthorizationType authorizationType,
            String territory, String segment, AuthorizationStatus status);
}
