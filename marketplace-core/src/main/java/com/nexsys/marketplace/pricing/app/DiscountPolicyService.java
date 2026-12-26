package com.nexsys.marketplace.pricing.app;

import com.nexsys.marketplace.pricing.domain.DiscountPolicy;
import com.nexsys.marketplace.pricing.domain.DiscountPolicyRepository;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Politicas de descuento (WF-17): definicion auditada y listado de las activas del tenant. */
@Service
public class DiscountPolicyService {

    private final DiscountPolicyRepository policies;

    public DiscountPolicyService(DiscountPolicyRepository policies) {
        this.policies = policies;
    }

    @Transactional
    @Audited(action = "DiscountPolicyDefined", resourceType = "DiscountPolicy")
    public DiscountPolicyResponse create(CreateDiscountPolicyRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        DiscountPolicy saved = policies.save(DiscountPolicy.create(tenantId, request.role(), request.partnerId(),
                request.manufacturerId(), request.maxDiscountPercent(), request.approvalThresholdPercent()));
        return DiscountPolicyResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<DiscountPolicyResponse> list() {
        UUID tenantId = TenantContextHolder.require();
        return policies.findActive(tenantId).stream().map(DiscountPolicyResponse::from).toList();
    }
}
