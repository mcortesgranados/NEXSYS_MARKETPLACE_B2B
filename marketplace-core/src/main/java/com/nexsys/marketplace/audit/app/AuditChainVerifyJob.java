package com.nexsys.marketplace.audit.app;

import com.nexsys.marketplace.audit.domain.AuditVerification;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Job diario {@code audit-chain-verify} (WF-14): recorre los tenants con eventos en {@code audit_event}
 * (funcion {@code tenants_with_audit_events()} de V8_2, {@code SECURITY DEFINER}) y verifica la cadena de
 * cada uno. Una cadena rota se registra como {@code ERROR} en el log (la alerta y el dashboard son WF-49).
 *
 * <p>La cabecera {@code audit_chain_head} y los eventos se leen bajo el ambito de cada tenant, con la RLS
 * activa. El cron se configura con {@code nexsys.audit.verify-cron}.</p>
 */
@Component
public class AuditChainVerifyJob {

    private static final Logger log = LoggerFactory.getLogger(AuditChainVerifyJob.class);

    private final AuditChainVerifier verifier;
    private final JdbcTemplate jdbc;

    public AuditChainVerifyJob(AuditChainVerifier verifier, JdbcTemplate jdbc) {
        this.verifier = verifier;
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${nexsys.audit.verify-cron:0 45 3 * * *}")
    public void verifyAllTenants() {
        List<UUID> tenants = jdbc.queryForList("select tenant_id from tenants_with_audit_events()", UUID.class);
        int broken = 0;
        for (UUID tenantId : tenants) {
            try (TenantContextHolder.Scope ignored = TenantContextHolder.open(tenantId)) {
                AuditVerification verification = verifier.verify(tenantId);
                if (verification.valid()) {
                    log.info("audit-chain-verify tenant={} eventos={} OK", tenantId, verification.events());
                } else {
                    broken++;
                    log.error("audit-chain-verify tenant={} CADENA ROTA en la secuencia {} ({}), cabeza={}",
                            tenantId, verification.brokenSequence(), verification.reason(),
                            verification.headSequence());
                }
            } catch (RuntimeException failure) {
                broken++;
                log.error("audit-chain-verify tenant={} error inesperado: {}", tenantId, failure.toString());
            }
        }
        log.info("audit-chain-verify fin: tenants={} cadenas rotas={}", tenants.size(), broken);
    }
}
