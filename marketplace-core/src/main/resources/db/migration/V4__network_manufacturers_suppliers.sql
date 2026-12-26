-- V4: red comercial, parte 1 - fabricantes, programas, autorizaciones y certificaciones (WF-05, etapa E2).
-- manufacturer y manufacturer_program son referencias globales de plataforma (sin tenant, lectura para
-- los tenants). manufacturer_authorization y certification son de negocio: llevan tenant_id, FK compuesta
-- al partner del mismo tenant y RLS ENABLE + FORCE + tenant_isolation.
-- La parte 2 (supplier, supplier_product, supplier_purchase_order - WF-06) entra en V4_1.

CREATE TABLE manufacturer (
    id           uuid PRIMARY KEY,
    code         varchar(32)  NOT NULL,
    legal_name   varchar(200) NOT NULL,
    brand_name   varchar(120),
    status       varchar(16)  NOT NULL,
    country      varchar(2)   NOT NULL,
    website      varchar(200),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    version      bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_manufacturer_code UNIQUE (code),
    CONSTRAINT chk_manufacturer_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_manufacturer_country CHECK (char_length(country) = 2)
);

CREATE TABLE manufacturer_program (
    id              uuid PRIMARY KEY,
    manufacturer_id uuid NOT NULL REFERENCES manufacturer (id),
    code            varchar(32)  NOT NULL,
    name            varchar(120) NOT NULL,
    tier            varchar(32)  NOT NULL,
    valid_from      date         NOT NULL,
    valid_to        date,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_manufacturer_program_code UNIQUE (manufacturer_id, code),
    CONSTRAINT chk_manufacturer_program_validity CHECK (valid_to IS NULL OR valid_to > valid_from)
);

CREATE TABLE manufacturer_authorization (
    id                 uuid PRIMARY KEY,
    tenant_id          uuid NOT NULL REFERENCES tenant (id),
    manufacturer_id    uuid NOT NULL REFERENCES manufacturer (id),
    partner_id         uuid NOT NULL,
    authorization_type varchar(32) NOT NULL,
    territory          varchar(16) NOT NULL,
    segment            varchar(32) NOT NULL,
    status             varchar(16) NOT NULL,
    valid_from         date        NOT NULL,
    valid_to           date        NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    created_by         uuid,
    revoked_at         timestamptz,
    revoked_by         uuid,
    revoke_reason      varchar(300),
    version            bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uk_manufacturer_authorization_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_manufacturer_authorization_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_manufacturer_authorization_status CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT chk_manufacturer_authorization_validity CHECK (valid_to >= valid_from),
    CONSTRAINT chk_manufacturer_authorization_type CHECK (authorization_type IN ('RESELLER', 'DISTRIBUTOR', 'SERVICE_PROVIDER'))
);

CREATE INDEX idx_manufacturer_authorization_lookup
    ON manufacturer_authorization (tenant_id, manufacturer_id, partner_id, status);

-- No puede haber dos autorizaciones ACTIVE identicas para el mismo partner, fabricante, tipo, territorio y segmento.
CREATE UNIQUE INDEX uk_manufacturer_authorization_active
    ON manufacturer_authorization (tenant_id, manufacturer_id, partner_id, authorization_type, territory, segment)
    WHERE status = 'ACTIVE';

CREATE TABLE certification (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    manufacturer_id uuid NOT NULL REFERENCES manufacturer (id),
    partner_id      uuid NOT NULL,
    code            varchar(64) NOT NULL,
    status          varchar(16) NOT NULL,
    valid_from      date        NOT NULL,
    valid_to        date        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    created_by      uuid,
    version         bigint      NOT NULL DEFAULT 0,
    CONSTRAINT uk_certification_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_certification_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT uk_certification_partner_code UNIQUE (tenant_id, partner_id, manufacturer_id, code),
    CONSTRAINT chk_certification_status CHECK (status IN ('ACTIVE', 'REVOKED')),
    CONSTRAINT chk_certification_validity CHECK (valid_to >= valid_from)
);

CREATE INDEX idx_certification_lookup ON certification (tenant_id, manufacturer_id, partner_id, code);

ALTER TABLE manufacturer_authorization ENABLE ROW LEVEL SECURITY;
ALTER TABLE manufacturer_authorization FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON manufacturer_authorization
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE certification ENABLE ROW LEVEL SECURITY;
ALTER TABLE certification FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON certification
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
