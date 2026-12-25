package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.AccessPolicy;
import com.nexsys.marketplace.identity.domain.AccessPolicyRepository;
import com.nexsys.marketplace.identity.domain.PolicyCondition;
import com.nexsys.marketplace.shared.audit.AuditRecord;
import com.nexsys.marketplace.shared.audit.AuditRecorder;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gestion de las politicas de acceso propias del tenant (WF-13): definir y listar. Cada alta deja un
 * {@code AuditEvent} {@code AccessPolicyDefined} (05 §7.3: cambio de configuracion). El alta no toca la
 * matriz base del {@code PermissionCatalog}: solo añade reglas al tenant.
 */
@Service
public class AccessPolicyService {

    private final AccessPolicyRepository policies;
    private final ConditionCodec conditionCodec;
    private final AuditRecorder auditRecorder;

    public AccessPolicyService(AccessPolicyRepository policies, ConditionCodec conditionCodec,
                               AuditRecorder auditRecorder) {
        this.policies = policies;
        this.conditionCodec = conditionCodec;
        this.auditRecorder = auditRecorder;
    }

    @Transactional
    public AccessPolicyResponse define(AccessPolicyRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        PolicyCondition condition = conditionCodec.parse(request.condition());
        String conditionJson = conditionCodec.toJson(condition);
        AccessPolicy policy = AccessPolicy.define(UUID.randomUUID(), tenantId, request.subject(), request.resource(),
                request.action(), conditionJson, request.effect(), request.priority(), request.description(),
                request.validFrom(), request.validTo(), actorId);
        AccessPolicy saved = policies.save(policy);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("subject", saved.getSubject());
        detail.put("resource", saved.getResource());
        detail.put("action", saved.getAction());
        detail.put("effect", saved.getEffect().name());
        detail.put("priority", saved.getPriority());
        detail.put("condition", saved.getConditionJson());
        auditRecorder.record(new AuditRecord("AccessPolicyDefined", "AccessPolicy", saved.getId(), actorId, detail));

        return AccessPolicyResponse.from(saved, conditionCodec.readTree(saved.getConditionJson()));
    }

    @Transactional(readOnly = true)
    public List<AccessPolicyResponse> list() {
        UUID tenantId = TenantContextHolder.require();
        return policies.findAll(tenantId).stream()
                .map(policy -> AccessPolicyResponse.from(policy, conditionCodec.readTree(policy.getConditionJson())))
                .toList();
    }
}
