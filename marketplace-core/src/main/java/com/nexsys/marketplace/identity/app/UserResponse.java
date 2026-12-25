package com.nexsys.marketplace.identity.app;

import com.nexsys.marketplace.identity.domain.UserAccount;

import java.util.List;
import java.util.UUID;

/** Vista HTTP de una cuenta de usuario (WF-12). Nunca incluye hash ni secreto alguno. */
public record UserResponse(
        UUID id,
        UUID tenantId,
        String email,
        String displayName,
        String status,
        int tokenVersion,
        List<String> roles) {

    public static UserResponse from(UserAccount user, List<String> roles) {
        return new UserResponse(
                user.getId(),
                user.getTenantId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getStatus().name(),
                user.getTokenVersion(),
                roles == null ? List.of() : List.copyOf(roles));
    }
}
