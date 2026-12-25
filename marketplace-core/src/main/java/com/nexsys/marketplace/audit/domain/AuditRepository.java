package com.nexsys.marketplace.audit.domain;

import com.nexsys.marketplace.shared.domain.PageResult;

import java.util.List;
import java.util.UUID;

/**
 * Puerto de la auditoria. La cadena de hash y la cabeza se calculan en la capa de aplicacion (WF-14);
 * el repositorio solo persiste y consulta con el tenant explicito.
 */
public interface AuditRepository {

    AuditEvent append(AuditEvent event);

    long countByTenant(UUID tenantId);

    /** Eventos encadenados del tenant ordenados por {@code sequence} ascendente (verificador). */
    List<AuditEvent> findChain(UUID tenantId);

    /** Consulta paginada para {@code GET /api/v1/audit-events}; filtros opcionales. */
    PageResult<AuditEvent> search(UUID tenantId, String resourceType, UUID resourceId, int page, int size);
}
