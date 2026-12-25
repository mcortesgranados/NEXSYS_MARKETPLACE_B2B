package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.ActorAttributesResolver;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

/**
 * Resolver por defecto de atributos del sujeto (WF-13): sin partner vinculado a la cuenta todavia
 * (llega en WF-07), el sujeto solo expone los atributos que arma {@code AuthorizationService}
 * ({@code actor.id}, {@code actor.subject}, {@code actor.tenantId}).
 */
@Component
public class DefaultActorAttributesResolver implements ActorAttributesResolver {

    @Override
    public Map<String, Object> resolve(UUID tenantId, UUID userId, String subject) {
        return Map.of();
    }
}
