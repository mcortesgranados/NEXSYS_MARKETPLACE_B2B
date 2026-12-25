package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.AccessPolicy;
import com.nexsys.marketplace.identity.domain.AccessPolicyRepository;
import com.nexsys.marketplace.identity.domain.ActorAttributesResolver;
import com.nexsys.marketplace.identity.domain.MembershipRepository;
import com.nexsys.marketplace.identity.domain.PermissionCatalog;
import com.nexsys.marketplace.identity.domain.PolicyCandidate;
import com.nexsys.marketplace.identity.domain.PolicyContext;
import com.nexsys.marketplace.identity.domain.PolicyDecision;
import com.nexsys.marketplace.identity.domain.PolicyEvaluator;
import com.nexsys.marketplace.shared.audit.AuditRecord;
import com.nexsys.marketplace.shared.audit.AuditRecorder;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.security.MarketplaceAuthenticationToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Autorizacion por politica y por atributo (WF-13, 05 §7.2). Resuelve el sujeto del token verificado,
 * sus roles efectivos <b>de la base del tenant</b> ({@code user_role}, no el claim), suma la matriz base
 * de {@link PermissionCatalog} y las politicas de {@code access_policy} vigentes, y evalua con
 * {@link PolicyEvaluator}.
 *
 * <p>Denegacion: {@code 403 NOT_AUTHORIZED} (o {@code 403 FORBIDDEN} si el sujeto no tiene ningun rol)
 * y deja un {@code AuditEvent} {@code AuthorizationDenied} con actor, accion, motivo, politica y
 * {@code correlationId}. Un acceso cross-tenant autorizado por una politica explicita deja
 * {@code CrossTenantAccess}. La evaluacion corre en una transaccion de solo lectura para que las
 * consultas bajo RLS vean el tenant del token.</p>
 */
@Service
public class AuthorizationService {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationService.class);
    private static final String ROLE_PREFIX = "ROLE_";

    private final AccessPolicyRepository policies;
    private final MembershipRepository memberships;
    private final ConditionCodec conditionCodec;
    private final ActorAttributesResolver actorAttributesResolver;
    private final AuditRecorder auditRecorder;

    public AuthorizationService(AccessPolicyRepository policies, MembershipRepository memberships,
                                ConditionCodec conditionCodec, ActorAttributesResolver actorAttributesResolver,
                                AuditRecorder auditRecorder) {
        this.policies = policies;
        this.memberships = memberships;
        this.conditionCodec = conditionCodec;
        this.actorAttributesResolver = actorAttributesResolver;
        this.auditRecorder = auditRecorder;
    }

    /** Evalua la accion y lanza {@code 403} si la politica la deniega. */
    @Transactional(readOnly = true)
    public PolicyDecision authorizeOrThrow(String resource, String action, Map<String, Object> resourceAttributes,
                                           UUID resourceId) {
        MarketplaceAuthenticationToken token = currentToken();
        UUID tenantId = token.tenantId();
        UUID userId = token.userId();
        Set<String> roles = effectiveRoles(token);
        Set<String> roleCodes = normalize(roles);

        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("tenant.id", tenantId.toString());
        if (userId != null) {
            attributes.put("actor.id", userId.toString());
        }
        if (token.subject() != null) {
            attributes.put("actor.subject", token.subject());
        }
        actorAttributesResolver.resolve(tenantId, userId, token.subject())
                .forEach((key, value) -> putIfPresent(attributes, "actor." + key, value));
        if (resourceAttributes != null) {
            resourceAttributes.forEach((key, value) -> putIfPresent(attributes, "resource." + key, value));
        }
        PolicyContext context = new PolicyContext(tenantId, userId, token.subject(), roleCodes, attributes);

        List<PolicyCandidate> candidates = new ArrayList<>(
                PermissionCatalog.defaultCandidates(roleCodes, resource, action));
        Instant now = Instant.now();
        for (AccessPolicy policy : policies.findEffective(tenantId, resource, action, now)) {
            try {
                candidates.add(policy.toCandidate(conditionCodec.parse(policy.getConditionJson())));
            } catch (RuntimeException unreadable) {
                log.error("Politica {} ilegible, se ignora: {}", policy.getId(), unreadable.getMessage());
            }
        }

        PolicyDecision decision = PolicyEvaluator.evaluate(context, candidates);
        if (!decision.allowed()) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("resource", resource);
            detail.put("action", action);
            detail.put("reason", decision.reason());
            detail.put("policyId", decision.policyId());
            detail.put("roles", List.copyOf(roleCodes));
            audit("AuthorizationDenied", resource, resourceId, userId, detail);
            if (PolicyDecision.NO_ROLES.equals(decision.reason())) {
                throw new DomainException(ErrorCode.FORBIDDEN, "El sujeto no tiene roles en el tenant");
            }
            throw new DomainException(ErrorCode.NOT_AUTHORIZED,
                    "La politica de acceso deniega " + resource + ":" + action + " (" + decision.reason() + ")");
        }
        if (decision.crossTenant()) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("resource", resource);
            detail.put("action", action);
            detail.put("policyId", decision.policyId());
            detail.put("resourceTenantId", attributes.get("resource.tenantId"));
            audit("CrossTenantAccess", resource, resourceId, userId, detail);
        }
        return decision;
    }

    private void audit(String action, String resource, UUID resourceId, UUID actorId, Map<String, Object> detail) {
        auditRecorder.record(new AuditRecord(action, "AccessCheck", resourceId, actorId, detail));
    }

    private static MarketplaceAuthenticationToken currentToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof MarketplaceAuthenticationToken token) {
            return token;
        }
        throw new DomainException(ErrorCode.UNAUTHENTICATED, "La solicitud no tiene un token valido");
    }

    /** Roles efectivos: los de la base del tenant si la cuenta esta verificada; si no, los del token. */
    private Set<String> effectiveRoles(MarketplaceAuthenticationToken token) {
        if (token.userId() != null) {
            return Set.copyOf(memberships.roleCodes(token.userId()));
        }
        Set<String> roles = new HashSet<>();
        for (GrantedAuthority authority : token.getAuthorities()) {
            String name = authority.getAuthority();
            if (name != null && name.startsWith(ROLE_PREFIX)) {
                roles.add(name.substring(ROLE_PREFIX.length()));
            }
        }
        return roles;
    }

    private static Set<String> normalize(Set<String> roles) {
        Set<String> normalized = new HashSet<>();
        for (String role : roles) {
            if (role != null && !role.isBlank()) {
                normalized.add(role.trim().toUpperCase(Locale.ROOT));
            }
        }
        return normalized;
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, String.valueOf(value));
        }
    }
}
