package com.nexsys.marketplace.identity.infra;

import com.nexsys.marketplace.identity.domain.ActorAttributesResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Atributos del sujeto contra la base (WF-07): {@code actor.partnerId} sale del partner al que pertenece
 * el usuario. El vinculo es el correo: un contacto de {@code partner_contact} con el mismo email que la
 * cuenta ({@code user_account.email}) del tenant. Si no hay contacto, el mapa va vacio y las condiciones
 * {@code attrEquals actor.partnerId …} no aplican (deniegan).
 *
 * <p>Vive en {@code identity.infra} y consulta las tablas por SQL, sin depender de clases de
 * {@code network} (PKG-02: contexto solo depende de otro por su paquete {@code api}). La consulta corre
 * dentro de la transaccion de {@code AuthorizationService}, que ya fijo {@code app.tenant_id} para la RLS.</p>
 */
@Component
public class PartnerActorAttributesResolver implements ActorAttributesResolver {

    private static final String PARTNER_BY_EMAIL = """
            select pc.partner_id
            from partner_contact pc
            join user_account ua
              on ua.tenant_id = pc.tenant_id and lower(ua.email) = lower(pc.email)
            where ua.id = ? and ua.tenant_id = ?
            order by pc.created_at asc
            limit 1
            """;

    private final JdbcTemplate jdbc;

    public PartnerActorAttributesResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, Object> resolve(UUID tenantId, UUID userId, String subject) {
        if (tenantId == null || userId == null) {
            return Map.of();
        }
        List<UUID> partnerIds = jdbc.query(PARTNER_BY_EMAIL,
                (rs, rowNum) -> rs.getObject(1, UUID.class), userId, tenantId);
        return partnerIds.isEmpty() || partnerIds.get(0) == null
                ? Map.of()
                : Map.of("partnerId", partnerIds.get(0).toString());
    }
}
