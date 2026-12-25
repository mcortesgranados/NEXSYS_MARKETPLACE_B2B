package com.nexsys.marketplace.audit.infra;

import com.nexsys.marketplace.audit.domain.AuditChainHead;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface AuditChainHeadJpaRepository extends JpaRepository<AuditChainHead, UUID> {

    /** Lock pesimista ({@code SELECT ... FOR UPDATE}) para serializar los append del mismo tenant. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from AuditChainHead h where h.tenantId = :tenantId")
    Optional<AuditChainHead> lockByTenantId(@Param("tenantId") UUID tenantId);
}
