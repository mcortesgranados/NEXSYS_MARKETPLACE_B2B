package com.nexsys.marketplace.shared.idempotency.infra;

import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyKey;
import com.nexsys.marketplace.shared.idempotency.domain.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

public interface IdempotencyRecordJpaRepository extends JpaRepository<IdempotencyRecord, IdempotencyKey> {

    /**
     * Purga transversal de claves caducadas. Es una funcion SQL {@code SECURITY DEFINER} (V14) porque el
     * rol de aplicacion no ve filas de otros tenants por RLS; solo borra registros vencidos y devuelve
     * el numero de filas borradas.
     */
    @Transactional
    @Query(value = "select purge_expired_idempotency(:now, :limit)", nativeQuery = true)
    int purgeExpired(@Param("now") Instant now, @Param("limit") int limit);
}
