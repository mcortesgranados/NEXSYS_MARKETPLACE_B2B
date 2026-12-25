package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.ApiCredential;
import com.nexsys.marketplace.identity.domain.ApiCredentialRepository;
import com.nexsys.marketplace.identity.domain.SecretHasher;
import com.nexsys.marketplace.shared.audit.Audited;
import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Emision, rotacion y revocacion de credenciales de API del tenant (WF-12).
 *
 * <p>El secreto en claro se genera con {@link SecureRandom} (32 bytes, base64url) y solo se devuelve
 * en la respuesta de emision o rotacion; la base guarda su hash. Al rotar, el hash anterior queda como
 * clave activa durante {@value #PREVIOUS_SECRET_GRACE_MINUTES} minutos (dos claves en rotacion, 05 §7.2).
 * Ni el secreto ni el hash se escriben en logs.</p>
 */
@Service
public class ApiCredentialService {

    static final long PREVIOUS_SECRET_GRACE_MINUTES = 24 * 60;

    private final ApiCredentialRepository credentials;
    private final SecretHasher hasher;
    private final SecureRandom random = new SecureRandom();

    public ApiCredentialService(ApiCredentialRepository credentials, SecretHasher hasher) {
        this.credentials = credentials;
        this.hasher = hasher;
    }

    @Transactional
    @Audited(action = "ApiCredentialIssued", resourceType = "ApiCredential")
    public IssuedApiCredentialResponse issue(IssueApiCredentialRequest request, UUID actorId) {
        UUID tenantId = TenantContextHolder.require();
        String secret = generateSecret();
        String clientId = generateClientId();
        ApiCredential credential = ApiCredential.issue(
                UUID.randomUUID(), tenantId, request.name(), clientId, hasher.hash(secret),
                request.scopes(), request.expiresAt(), actorId);
        ApiCredential saved = credentials.save(credential);
        return new IssuedApiCredentialResponse(
                saved.getId(), saved.getClientId(), saved.getName(), saved.getScopes(),
                saved.getExpiresAt(), secret, null);
    }

    @Transactional
    @Audited(action = "ApiCredentialRotated", resourceType = "ApiCredential")
    public IssuedApiCredentialResponse rotate(UUID id, UUID actorId) {
        ApiCredential credential = load(TenantContextHolder.require(), id);
        String secret = generateSecret();
        Instant previousValidUntil = Instant.now().plus(Duration.ofMinutes(PREVIOUS_SECRET_GRACE_MINUTES));
        credential.rotate(hasher.hash(secret), previousValidUntil, actorId);
        ApiCredential saved = credentials.save(credential);
        return new IssuedApiCredentialResponse(
                saved.getId(), saved.getClientId(), saved.getName(), saved.getScopes(),
                saved.getExpiresAt(), secret, saved.getPreviousSecretExpiresAt());
    }

    @Transactional
    @Audited(action = "ApiCredentialRevoked", resourceType = "ApiCredential")
    public void revoke(UUID id, UUID actorId) {
        ApiCredential credential = load(TenantContextHolder.require(), id);
        credential.revoke(Instant.now(), actorId);
        credentials.save(credential);
    }

    private ApiCredential load(UUID tenantId, UUID id) {
        return credentials.findById(tenantId, id)
                .orElseThrow(() -> new DomainException(ErrorCode.NOT_FOUND, "Credencial no encontrada: " + id));
    }

    private String generateSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String generateClientId() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return "mc_" + HexFormat.of().formatHex(bytes);
    }
}
