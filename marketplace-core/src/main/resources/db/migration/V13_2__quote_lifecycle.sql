-- V13_2: estados, aprobacion y vigencia de la cotizacion (WF-24, etapa E7, parte 3 de V13).
-- 1) quote_transition: libro append-only de cambios de estado (de, a, actor, motivo, fecha); trigger impide
--    UPDATE y DELETE.
-- 2) quote_approval: decision de aprobacion (APPROVED | REJECTED) sobre una version de la cotizacion, con
--    actor, motivo y fecha; indice unico parcial: una sola aprobacion decidida por version.
-- RLS ENABLE + FORCE + tenant_isolation en las dos.

CREATE TABLE quote_transition (
    id          uuid PRIMARY KEY,
    tenant_id   uuid NOT NULL REFERENCES tenant (id),
    quote_id    uuid NOT NULL,
    from_status varchar(24),
    to_status   varchar(24) NOT NULL,
    actor_id    uuid,
    reason      varchar(300),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_quote_transition_quote FOREIGN KEY (tenant_id, quote_id) REFERENCES quote (tenant_id, id)
);

CREATE INDEX idx_quote_transition_quote ON quote_transition (tenant_id, quote_id, occurred_at);

CREATE TABLE quote_approval (
    id             uuid PRIMARY KEY,
    tenant_id      uuid NOT NULL REFERENCES tenant (id),
    quote_id       uuid NOT NULL,
    version_id     uuid NOT NULL,
    decision       varchar(16) NOT NULL,
    actor_id       uuid,
    reason         varchar(300),
    decided_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_quote_approval_quote FOREIGN KEY (tenant_id, quote_id) REFERENCES quote (tenant_id, id),
    CONSTRAINT fk_quote_approval_version FOREIGN KEY (tenant_id, version_id) REFERENCES quote_version (tenant_id, id),
    CONSTRAINT chk_quote_approval_decision CHECK (decision IN ('APPROVED', 'REJECTED'))
);

CREATE UNIQUE INDEX uk_quote_approval_version ON quote_approval (tenant_id, version_id);

ALTER TABLE quote_transition ENABLE ROW LEVEL SECURITY;
ALTER TABLE quote_transition FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON quote_transition
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE quote_approval ENABLE ROW LEVEL SECURITY;
ALTER TABLE quote_approval FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON quote_approval
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

CREATE OR REPLACE FUNCTION quote_transition_append_only() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'quote_transition es append-only';
END;
$$;

CREATE TRIGGER quote_transition_append_only_trigger
    BEFORE UPDATE OR DELETE ON quote_transition
    FOR EACH ROW EXECUTE FUNCTION quote_transition_append_only();

-- Job expire-quotes (WF-24): tenants con cotizaciones para el barrido por lote.
CREATE OR REPLACE FUNCTION quote_tenants() RETURNS SETOF uuid
    LANGUAGE sql SECURITY DEFINER STABLE
    SET search_path = public AS $$
    SELECT DISTINCT tenant_id FROM quote;
$$;
