-- V2: esquema transversal de robustez (WF-03).
-- Idempotencia HTTP, inbox de consumidores, outbox ampliado y auditoria encadenada.
-- PostgreSQL 15+.

-- Devuelve el tenant de la transaccion actual; NULL si no se fijo (la politica RLS lo trata como "ninguna fila").
CREATE OR REPLACE FUNCTION app_tenant_id()
RETURNS uuid
LANGUAGE sql
STABLE
AS $$
    SELECT nullif(current_setting('app.tenant_id', true), '')::uuid
$$;

CREATE TABLE idempotency_record (
    tenant_id       uuid         NOT NULL REFERENCES tenant (id),
    key             varchar(64)  NOT NULL,
    operation       varchar(160) NOT NULL,
    request_hash    varchar(64)     NOT NULL,
    status          varchar(16)  NOT NULL,
    response_status integer,
    response_body   jsonb,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    expires_at      timestamptz  NOT NULL,
    CONSTRAINT pk_idempotency_record PRIMARY KEY (tenant_id, key),
    CONSTRAINT chk_idempotency_key_length CHECK (char_length(key) BETWEEN 16 AND 64),
    CONSTRAINT chk_idempotency_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT chk_idempotency_completed_has_response CHECK (status <> 'COMPLETED' OR response_status IS NOT NULL)
);

CREATE INDEX idx_idempotency_expires_at ON idempotency_record (expires_at);

CREATE TABLE inbox_message (
    consumer     varchar(120) NOT NULL,
    message_id   uuid         NOT NULL,
    tenant_id    uuid,
    processed_at timestamptz  NOT NULL DEFAULT now(),
    status       varchar(16)  NOT NULL,
    error        varchar(2000),
    CONSTRAINT pk_inbox_message PRIMARY KEY (consumer, message_id),
    CONSTRAINT chk_inbox_status CHECK (status IN ('PROCESSED', 'FAILED'))
);

CREATE INDEX idx_inbox_tenant ON inbox_message (tenant_id, processed_at);

ALTER TABLE outbox_event
    ADD COLUMN tenant_id       uuid,
    ADD COLUMN event_version   integer     NOT NULL DEFAULT 1,
    ADD COLUMN next_attempt_at timestamptz,
    ADD COLUMN last_error      varchar(2000),
    ADD COLUMN locked_until    timestamptz,
    ADD COLUMN created_at      timestamptz NOT NULL DEFAULT now();

ALTER TABLE outbox_event
    ADD CONSTRAINT fk_outbox_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    ADD CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'PUBLISHING', 'PUBLISHED', 'FAILED')),
    ADD CONSTRAINT chk_outbox_event_version CHECK (event_version >= 1);

CREATE INDEX idx_outbox_claim ON outbox_event (status, next_attempt_at, created_at);

ALTER TABLE audit_event
    ADD COLUMN sequence      bigint,
    ADD COLUMN hash          varchar(64),
    ADD COLUMN previous_hash varchar(64),
    ADD COLUMN before_hash   varchar(64),
    ADD COLUMN after_hash    varchar(64);

ALTER TABLE audit_event
    ADD CONSTRAINT uk_audit_tenant_sequence UNIQUE (tenant_id, sequence);

CREATE TABLE audit_chain_head (
    tenant_id     uuid PRIMARY KEY REFERENCES tenant (id),
    last_sequence bigint NOT NULL DEFAULT 0,
    last_hash     varchar(64),
    updated_at    timestamptz NOT NULL DEFAULT now()
);

CREATE OR REPLACE FUNCTION audit_event_append_only()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'audit_event es append-only: % no permitido', TG_OP;
END;
$$;

CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW
    EXECUTE FUNCTION audit_event_append_only();
