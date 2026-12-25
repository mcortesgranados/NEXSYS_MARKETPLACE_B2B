package com.nexsys.marketplace.audit.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de la cabeza de cadena ({@code audit_chain_head}) (WF-14). */
public interface AuditChainHeadRepository {

    /** Lee la cabeza con bloqueo pesimista ({@code FOR UPDATE}); vacio si el tenant aun no tiene cadena. */
    Optional<AuditChainHead> lockByTenantId(UUID tenantId);

    /** Lectura sin bloqueo (verificador). */
    Optional<AuditChainHead> findByTenantId(UUID tenantId);

    /** Persiste la cabeza (alta del primer evento o avance). */
    AuditChainHead save(AuditChainHead head);
}
