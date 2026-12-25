-- V8_1: autorizacion por politica y por atributo (WF-13, parte 2 de E4).
-- 1) access_policy: reglas declarativas del tenant (subject, resource, action, condition_json, effect) que
--    se suman a la matriz rol x accion del PermissionCatalog. DENY prevalece sobre ALLOW y la ausencia de
--    politica que permita deniega (por defecto: denegar, 05 §7.2).
-- 2) audit_event.correlation_id pasa de uuid a varchar(64) para guardar el X-Correlation-Id real de la
--    peticion (8 a 64 caracteres, no siempre UUID), alineado con outbox_event.correlation_id de V14_2.
--    Es un expand sin perdida: los uuid existentes se conservan como texto.
-- RLS ENABLE + FORCE + tenant_isolation en access_policy. PostgreSQL 15+.

CREATE TABLE access_policy (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenant (id),
    subject varchar(120) NOT NULL,
    resource varchar(64) NOT NULL,
    action varchar(32) NOT NULL,
    condition_json jsonb,
    effect varchar(8) NOT NULL,
    priority integer NOT NULL DEFAULT 100,
    enabled boolean NOT NULL DEFAULT true,
    valid_from timestamptz,
    valid_to timestamptz,
    description varchar(400),
    created_at timestamptz NOT NULL DEFAULT now(),
    created_by uuid,
    updated_at timestamptz,
    updated_by uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT chk_access_policy_effect CHECK (effect IN ('ALLOW', 'DENY')),
    CONSTRAINT chk_access_policy_subject CHECK (subject = '*' OR subject ~ '^(role|user|sub):.+$'),
    CONSTRAINT chk_access_policy_resource CHECK (resource ~ '^[a-z][a-z0-9-]{1,63}$'),
    CONSTRAINT chk_access_policy_action CHECK (action ~ '^[a-z][a-z0-9-]{1,31}$'),
    CONSTRAINT chk_access_policy_priority CHECK (priority BETWEEN 0 AND 1000),
    CONSTRAINT chk_access_policy_validity CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to > valid_from),
    CONSTRAINT uk_access_policy_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX idx_access_policy_lookup ON access_policy (tenant_id, resource, action) WHERE enabled;

-- Row Level Security: cada tenant solo ve y escribe sus propias politicas.
ALTER TABLE access_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE access_policy FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON access_policy
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE audit_event
    ALTER COLUMN correlation_id TYPE varchar(64) USING correlation_id::text;
