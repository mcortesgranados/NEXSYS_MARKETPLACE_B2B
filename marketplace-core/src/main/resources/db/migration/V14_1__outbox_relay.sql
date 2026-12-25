-- V14_1: relay del outbox transaccional y barrido de PUBLISHING huerfanos (WF-30).
-- La numeracion 14_1 ubica la migracion en E8 sin ocupar V15..V18 (reservados en 06 para E9..E12).
-- El relay y el sweeper corren sin contexto de tenant y deben operar filas de todos los tenants;
-- como outbox_event tiene RLS FORCE, el rol de aplicacion (marketplace_app, sin BYPASSRLS) no puede
-- hacerlo directamente. Las funciones son SECURITY DEFINER propiedad del rol que aplica migraciones
-- (administrador con BYPASSRLS/superusuario), mismo patron que purge_expired_idempotency (V14):
-- exponen solo las operaciones acotadas del relay y no abren lectura general entre tenants.
-- PostgreSQL 15+.

-- Backoff del relay: 5, 10, 20, 40, 80, 160 y luego 300 s (tope). El intento 10 pasa a FAILED.
CREATE OR REPLACE FUNCTION outbox_retry_backoff_seconds(p_retry_count integer)
RETURNS integer
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT LEAST(300, (5 * power(2, GREATEST(COALESCE(p_retry_count, 1) - 1, 0)))::integer)
$$;

-- Reclamo atomico de un lote: PENDING con next_attempt_at vencido -> PUBLISHING con lock de 30 s.
-- El UPDATE ... FOR UPDATE SKIP LOCKED garantiza que dos relays concurrentes no reciban la misma fila.
CREATE OR REPLACE FUNCTION claim_outbox_events(p_now timestamptz, p_limit integer)
RETURNS TABLE (
    event_id uuid,
    tenant_id uuid,
    aggregate_type varchar,
    aggregate_id uuid,
    event_type varchar,
    event_version integer,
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
        ORDER BY o.created_at, o.id
        LIMIT GREATEST(LEAST(COALESCE(p_limit, 100), 1000), 1)
        FOR UPDATE SKIP LOCKED
    ), claimed AS (
        UPDATE outbox_event o
        SET status = 'PUBLISHING',
            locked_until = p_now + interval '30 seconds'
        FROM candidates c
        WHERE o.id = c.id
        RETURNING o.id, o.tenant_id, o.aggregate_type, o.aggregate_id, o.event_type,
                  o.event_version, o.payload, o.occurred_at, o.retry_count, o.locked_until, o.created_at
    )
    SELECT c.id, c.tenant_id, c.aggregate_type, c.aggregate_id, c.event_type,
           c.event_version, c.payload::text, c.occurred_at, c.retry_count, c.locked_until, c.created_at
    FROM claimed c
    ORDER BY c.created_at, c.id;
END;
$$;

-- Confirmacion de publicacion: PUBLISHING -> PUBLISHED con published_at. Devuelve false si la fila
-- ya no esta en PUBLISHING (por ejemplo, fue liberada por el sweeper y reclamada por otro relay).
CREATE OR REPLACE FUNCTION mark_outbox_published(p_event_id uuid, p_now timestamptz)
RETURNS boolean
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    UPDATE outbox_event
    SET status = 'PUBLISHED',
        published_at = p_now,
        locked_until = NULL,
        next_attempt_at = NULL,
        last_error = NULL
    WHERE id = p_event_id
      AND status = 'PUBLISHING';
    RETURN FOUND;
END;
$$;

-- Fallo de publicacion: incrementa retry_count, guarda last_error y calcula next_attempt_at con
-- backoff; al llegar a p_max_retries (10) pasa a FAILED. Devuelve el estado resultante o NULL si la
-- fila ya no estaba en PUBLISHING.
CREATE OR REPLACE FUNCTION mark_outbox_failed(p_event_id uuid, p_now timestamptz, p_error varchar, p_max_retries integer)
RETURNS varchar
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_retry integer;
    v_max integer := GREATEST(COALESCE(p_max_retries, 10), 1);
    v_status varchar;
BEGIN
    SELECT retry_count + 1
    INTO v_retry
    FROM outbox_event
    WHERE id = p_event_id
      AND status = 'PUBLISHING'
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    v_status := CASE WHEN v_retry >= v_max THEN 'FAILED' ELSE 'PENDING' END;

    UPDATE outbox_event
    SET retry_count = v_retry,
        status = v_status,
        last_error = left(COALESCE(p_error, 'Error desconocido en la publicacion'), 2000),
        locked_until = NULL,
        next_attempt_at = CASE WHEN v_status = 'PENDING'
                               THEN p_now + make_interval(secs => outbox_retry_backoff_seconds(v_retry))
                               ELSE NULL END
    WHERE id = p_event_id;

    RETURN v_status;
END;
$$;

-- Barrido de PUBLISHING huerfanos: lock vencido hace mas de 2 minutos (el lock dura 30 s, asi que
-- son ~2.5 min desde el reclamo sin confirmacion). Libera a PENDING recalculando next_attempt_at, o
-- pasa a FAILED al agotar intentos. Lote con SKIP LOCKED para admitir varios sweepers.
CREATE OR REPLACE FUNCTION sweep_outbox_publishing(p_now timestamptz, p_limit integer, p_max_retries integer)
RETURNS TABLE (event_id uuid, new_status varchar)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
    WITH orphans AS (
        SELECT o.id
        FROM outbox_event o
        WHERE o.status = 'PUBLISHING'
          AND o.locked_until IS NOT NULL
          AND o.locked_until < p_now - interval '2 minutes'
        ORDER BY o.locked_until, o.id
        LIMIT GREATEST(LEAST(COALESCE(p_limit, 500), 1000), 1)
        FOR UPDATE SKIP LOCKED
    ), swept AS (
        UPDATE outbox_event o
        SET retry_count = o.retry_count + 1,
            status = CASE WHEN o.retry_count + 1 >= GREATEST(COALESCE(p_max_retries, 10), 1)
                          THEN 'FAILED' ELSE 'PENDING' END,
            last_error = 'Lock de publicacion expirado sin confirmacion (outbox-sweeper)',
            locked_until = NULL,
            next_attempt_at = CASE WHEN o.retry_count + 1 >= GREATEST(COALESCE(p_max_retries, 10), 1)
                                   THEN NULL
                                   ELSE p_now + make_interval(secs => outbox_retry_backoff_seconds(o.retry_count + 1)) END
        FROM orphans x
        WHERE o.id = x.id
        RETURNING o.id, o.status
    )
    SELECT s.id, s.status FROM swept s;
END;
$$;

CREATE INDEX idx_outbox_publishing_lock ON outbox_event (locked_until)
    WHERE status = 'PUBLISHING';
