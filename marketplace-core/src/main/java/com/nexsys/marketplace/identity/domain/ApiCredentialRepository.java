package com.nexsys.marketplace.identity.domain;

import java.util.Optional;
import java.util.UUID;

/** Puerto de persistencia de {@link ApiCredential} (WF-12). */
public interface ApiCredentialRepository {

    ApiCredential save(ApiCredential credential);

    Optional<ApiCredential> findById(UUID tenantId, UUID id);
}
