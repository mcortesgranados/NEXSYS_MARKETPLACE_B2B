package com.nexsys.marketplace.integration.infra;

import com.nexsys.marketplace.integration.domain.ClaimedOutboxEvent;
import com.nexsys.marketplace.integration.domain.OutboxRelayStore;
import com.nexsys.marketplace.integration.domain.SweptOutboxEvent;
import com.nexsys.marketplace.shared.events.EventEnvelope;
import com.nexsys.marketplace.shared.outbox.domain.OutboxStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adaptador de {@link OutboxRelayStore} sobre las funciones SQL {@code SECURITY DEFINER} de V14_1.
 *
 * <p>El relay no tiene tenant en contexto y la tabla {@code outbox_event} tiene RLS FORCE: las
 * funciones son la unica puerta para reclamar, confirmar, fallar y barrer filas de todos los tenants.
 * Cada llamada es atomica; fuera de una transaccion externa (como en el relay real) se confirma al
 * volver, de modo que el estado {@code PUBLISHING} y su lock son visibles antes de publicar en Kafka.</p>
 */
@Repository
public class JdbcOutboxRelayStore implements OutboxRelayStore {

    private final JdbcTemplate jdbc;

    public JdbcOutboxRelayStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ClaimedOutboxEvent> claim(Instant now, int limit) {
        return jdbc.query("""
                SELECT event_id, tenant_id, aggregate_type, aggregate_id, aggregate_version, event_type,
                       event_version, correlation_id, causation_id, payload, occurred_at, retry_count,
                       locked_until, created_at
                FROM claim_outbox_events(?, ?)
                """,
                (rs, rowNum) -> new ClaimedOutboxEvent(
                        new EventEnvelope(
                                rs.getObject("event_id", UUID.class),
                                rs.getObject("tenant_id", UUID.class),
                                rs.getString("aggregate_type"),
                                rs.getObject("aggregate_id", UUID.class),
                                rs.getInt("aggregate_version"),
                                rs.getString("event_type"),
                                rs.getInt("event_version"),
                                rs.getString("correlation_id"),
                                rs.getObject("causation_id", UUID.class),
                                rs.getString("payload"),
                                instant(rs.getObject("occurred_at", OffsetDateTime.class))),
                        rs.getInt("retry_count"),
                        instant(rs.getObject("locked_until", OffsetDateTime.class))),
                toOffsetDateTime(now), limit);
    }

    @Override
    public boolean markPublished(UUID eventId, Instant now) {
        Boolean updated = jdbc.queryForObject(
                "SELECT mark_outbox_published(?, ?)", Boolean.class, eventId, toOffsetDateTime(now));
        return Boolean.TRUE.equals(updated);
    }

    @Override
    public Optional<OutboxStatus> markFailed(UUID eventId, Instant now, String error, int maxRetries) {
        String status = jdbc.queryForObject(
                "SELECT mark_outbox_failed(?, ?, ?, ?)", String.class,
                eventId, toOffsetDateTime(now), error, maxRetries);
        return Optional.ofNullable(status).map(OutboxStatus::valueOf);
    }

    @Override
    public List<SweptOutboxEvent> sweepOrphans(Instant now, int limit, int maxRetries) {
        return jdbc.query("""
                SELECT event_id, new_status
                FROM sweep_outbox_publishing(?, ?, ?)
                """,
                (rs, rowNum) -> new SweptOutboxEvent(
                        rs.getObject("event_id", UUID.class),
                        OutboxStatus.valueOf(rs.getString("new_status"))),
                toOffsetDateTime(now), limit, maxRetries);
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        // micros: PostgreSQL guarda timestamptz con precision de microsegundos; redondear aqui evita
        // comparar en Java un valor con mas precision que el persistido.
        return OffsetDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
