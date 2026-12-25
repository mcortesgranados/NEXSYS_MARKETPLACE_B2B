package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.InvalidTokenException;
import com.nexsys.marketplace.identity.domain.UserAccount;
import com.nexsys.marketplace.identity.domain.UserAccountRepository;
import com.nexsys.marketplace.identity.domain.UserStatus;
import com.nexsys.marketplace.shared.tenant.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Verifica que un JWT valido corresponda a una sesion vigente (WF-12): la cuenta existe en el tenant
 * del claim {@code tid} (bajo RLS), esta {@code ACTIVE} y su {@code token_version} coincide con el
 * claim {@code tv}. Cualquier diferencia es {@link InvalidTokenException} (401).
 */
@Service
public class TokenVerifier {

    private final UserAccountRepository users;

    public TokenVerifier(UserAccountRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public VerifiedUser verify(UUID tenantId, String subject, int tokenVersion) {
        UUID contextTenant = TenantContextHolder.require();
        if (!contextTenant.equals(tenantId)) {
            throw new InvalidTokenException("El tenant del contexto no coincide con el del token");
        }
        if (subject == null || subject.isBlank()) {
            throw new InvalidTokenException("El token no trae el claim sub");
        }
        UserAccount user = users.findBySubject(tenantId, subject)
                .orElseThrow(() -> new InvalidTokenException("La identidad del token no existe en el tenant"));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new InvalidTokenException("La cuenta del usuario no esta activa");
        }
        if (user.getTokenVersion() != tokenVersion) {
            throw new InvalidTokenException("El token fue revocado");
        }
        return new VerifiedUser(user.getId(), user.getEmail());
    }

    /** Identidad local verificada de la solicitud. */
    public record VerifiedUser(UUID userId, String email) {
    }
}
