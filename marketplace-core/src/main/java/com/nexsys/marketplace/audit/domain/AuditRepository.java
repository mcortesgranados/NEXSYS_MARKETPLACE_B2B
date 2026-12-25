package com.nexsys.marketplace.audit.domain;

import java.util.UUID;

/** Puerto de escritura de la auditoria. La cadena de hash se calcula en la capa de aplicacion (WF-14). */
public interface AuditRepository {

    AuditEvent append(AuditEvent event);

    long countByTenant(UUID tenantId);
}
