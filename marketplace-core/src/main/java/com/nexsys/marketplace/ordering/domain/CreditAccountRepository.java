package com.nexsys.marketplace.ordering.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de repositorio de {@link CreditAccount} (WF-27); el adaptador JPA vive en {@code ordering.infra}. */
public interface CreditAccountRepository {

    CreditAccount save(CreditAccount account);

    /** Cuenta del partner en la moneda, con bloqueo pesimista de fila para movimientos de cupo. */
    Optional<CreditAccount> findForUpdate(UUID tenantId, UUID partnerId, String currency);

    /** Cualquier cuenta del partner (para distinguir "sin linea" de "moneda distinta"). */
    Optional<CreditAccount> findAnyByPartner(UUID tenantId, UUID partnerId);

    Optional<CreditAccount> findByPartnerAndCurrency(UUID tenantId, UUID partnerId, String currency);

    List<CreditAccount> findByPartner(UUID tenantId, UUID partnerId);

    List<CreditAccount> findAllByTenant(UUID tenantId);
}
