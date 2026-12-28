package com.nexsys.marketplace.ordering.infra;

import com.nexsys.marketplace.ordering.domain.CreditAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Detalle tecnico de persistencia de {@link CreditAccount} (WF-27). */
public interface CreditAccountJpaRepository extends JpaRepository<CreditAccount, UUID> {

    Optional<CreditAccount> findByTenantIdAndPartnerIdAndCurrency(UUID tenantId, UUID partnerId, String currency);

    Optional<CreditAccount> findFirstByTenantIdAndPartnerIdOrderByCreatedAtAsc(UUID tenantId, UUID partnerId);

    List<CreditAccount> findByTenantIdAndPartnerIdOrderByCurrencyAsc(UUID tenantId, UUID partnerId);

    List<CreditAccount> findByTenantIdOrderByPartnerIdAscCurrencyAsc(UUID tenantId);

    /** Lectura con SELECT ... FOR UPDATE: serializa las reservas concurrentes por el ultimo cupo (P-17). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from CreditAccount a where a.tenantId = :tenantId and a.partnerId = :partnerId "
            + "and a.currency = :currency")
    Optional<CreditAccount> findForUpdate(@Param("tenantId") UUID tenantId, @Param("partnerId") UUID partnerId,
                                          @Param("currency") String currency);
}
