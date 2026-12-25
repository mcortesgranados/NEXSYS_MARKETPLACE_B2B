package com.nexsys.marketplace.identity.app;

import java.util.List;
import java.util.UUID;

/**
 * Identidad efectiva de la solicitud autenticada ({@code GET /api/v1/me}, WF-12): usuario local,
 * tenant del claim {@code tid}, sujeto del IdP y roles/permisos resueltos en la base bajo RLS.
 */
public record MeResponse(
        UUID userId,
        UUID tenantId,
        String subject,
        String email,
        String displayName,
        String status,
        List<String> roles,
        List<String> permissions) {
}
