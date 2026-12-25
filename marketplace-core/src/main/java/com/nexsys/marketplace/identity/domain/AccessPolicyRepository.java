package com.nexsys.marketplace.identity.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@code access_policy} (WF-13). Todo consulta con el tenant explicito. */
public interface AccessPolicyRepository {

    AccessPolicy save(AccessPolicy policy);

    /** Politicas habilitadas y vigentes del tenant para la accion pedida, ordenadas por prioridad. */
    List<AccessPolicy> findEffective(UUID tenantId, String resource, String action, Instant at);

    List<AccessPolicy> findAll(UUID tenantId);

    Optional<AccessPolicy> findById(UUID tenantId, UUID id);
}
