-- V14_2: sobre de eventos completo y reclamo ordenado por agregado (WF-30).
-- Cierra la deuda de diseno de 05 §3.3: outbox_event gana aggregate_version, correlation_id y
-- causation_id; el sobre que viaja por el broker los lleva; y el relay no reclama un evento si hay
-- otro anterior del mismo agregado en PENDING, PUBLISHING o FAILED (orden por agregado; un FAILED
-- bloquea a los posteriores hasta el replay manual). PostgreSQL 15+.

ALTER TABLE outbox_event
    ADD COLUMN aggregate_version integer,
    ADD COLUMN correlation_id    varchar(64),
    ADD COLUMN causation_id      uuid;

-- Backfill de filas existentes: version consecutiva por (tenant_id, aggregate_id) en orden de ocurrencia.
WITH numbered AS (
    SELECT id,
           row_number() OVER (PARTITION BY tenant_id, aggregate_id ORDER BY occurred_at, id) AS rn
    FROM outbox_event
)
UPDATE outbox_event o
SET aggregate_version = n.rn
FROM numbered n
WHERE o.id = n.id;

ALTER TABLE outbox_event
    ALTER COLUMN aggregate_version SET NOT NULL,
    ADD CONSTRAINT chk_outbox_aggregate_version CHECK (aggregate_version >= 1);

-- Una sola fila por (tenant, agregado, version): el incremental de OutboxWriter es verificable en la base.
-- Los eventos de plataforma (tenant_id NULL) quedan fuera del unico porque NULL no colisiona.
CREATE UNIQUE INDEX uk_outbox_aggregate_version
    ON outbox_event (tenant_id, aggregate_id, aggregate_version);

-- Reclamo atomico de un lote en orden por agregado: PENDING con next_attempt_at vencido ->
-- PUBLISHING con lock de 30 s. Un evento solo es candidato si no existe un evento anterior del mismo
-- agregado (menor aggregate_version) en PENDING, PUBLISHING o FAILED. El UPDATE ... FOR UPDATE SKIP
-- LOCKED garantiza que dos relays concurrentes no reciban la misma fila. Cambia el tipo de retorno:
-- por eso se elimina la version de V14_1 antes de crearla.
DROP FUNCTION IF EXISTS claim_outbox_events(timestamptz, integer);

CREATE FUNCTION claim_outbox_events(p_now timestamptz, p_limit integer)
RETURNS TABLE (
    event_id uuid,
    tenant_id uuid,
    aggregate_type varchar,
    aggregate_id uuid,
    aggregate_version integer,
    event_type varchar,
    event_version integer,
    correlation_id varchar,
    causation_id uuid,
    payload text,
    occurred_at timestamptz,
    retry_count integer,
    locked_until timestamptz,
    created_at timestamptz
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
    WITH candidates AS (
        SELECT o.id
        FROM outbox_event o
        WHERE o.status = 'PENDING'
          AND (o.next_attempt_at IS NULL OR o.next_attempt_at <= p_now)
          AND NOT EXISTS (
              SELECT 1
              FROM outbox_event prev
              WHERE prev.tenant_id IS NOT DISTINCT FROM o.tenant_id
                AND prev.aggregate_id = o.aggregate_id
                AND prev.aggregate_version < o.aggregate_version
                AND prev.status IN ('PENDING', 'PUBLISHING', 'FAILED')
          )
        ORDER BY o.created_at, o.id
        LIMIT GREATEST(LEAST(COALESCE(p_limit, 100), 1000), 1)
        FOR UPDATE SKIP LOCKED
    ), claimed AS (
        UPDATE outbox_event o
        SET status = 'PUBLISHING',
            locked_until = p_now + interval '30 seconds'
        FROM candidates c
        WHERE o.id = c.id
        RETURNING o.id, o.tenant_id, o.aggregate_type, o.aggregate_id, o.aggregate_version, o.event_type,
                  o.event_version, o.correlation_id, o.causation_id, o.payload, o.occurred_at, o.retry_count,
                  o.locked_until, o.created_at
    )
    SELECT c.id, c.tenant_id, c.aggregate_type, c.aggregate_id, c.aggregate_version, c.event_type,
           c.event_version, c.correlation_id, c.causation_id, c.payload::text, c.occurred_at, c.retry_count,
           c.locked_until, c.created_at
    FROM claimed c
    ORDER BY c.created_at, c.id;
END;
$$;
