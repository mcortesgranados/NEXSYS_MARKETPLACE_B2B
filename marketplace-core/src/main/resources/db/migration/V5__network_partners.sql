-- V5: red comercial, partners, contactos, direcciones y clientes finales (WF-07, etapa E2).
-- 1) Amplia partner con jerarquia (parent_id), territorio, segmento, plazo de pago y estado de riesgo.
-- 2) partner_contact y partner_address (FISCAL/SHIPPING): la direccion es inmutable una vez creada (no
--    hay UPDATE ni DELETE en la API) para que una orden emitida no cambie hacia atras.
-- 3) end_customer: siempre colgado de un partner reseller del mismo tenant (FK compuesta).
-- RLS ENABLE + FORCE + tenant_isolation en las tres tablas nuevas (partner ya la tiene de V3).

ALTER TABLE partner ADD COLUMN parent_id uuid;
ALTER TABLE partner ADD COLUMN territory varchar(16);
ALTER TABLE partner ADD COLUMN segment varchar(32);
ALTER TABLE partner ADD COLUMN payment_terms integer NOT NULL DEFAULT 0;
ALTER TABLE partner ADD COLUMN risk_status varchar(16) NOT NULL DEFAULT 'NORMAL';

ALTER TABLE partner ADD CONSTRAINT fk_partner_parent
    FOREIGN KEY (tenant_id, parent_id) REFERENCES partner (tenant_id, id);
ALTER TABLE partner ADD CONSTRAINT chk_partner_payment_terms CHECK (payment_terms >= 0);
ALTER TABLE partner ADD CONSTRAINT chk_partner_risk_status CHECK (risk_status IN ('NORMAL', 'WATCH', 'BLOCKED'));
ALTER TABLE partner ADD CONSTRAINT chk_partner_not_own_parent CHECK (parent_id IS NULL OR parent_id <> id);

CREATE TABLE partner_contact (
    id         uuid PRIMARY KEY,
    tenant_id  uuid NOT NULL REFERENCES tenant (id),
    partner_id uuid NOT NULL,
    name       varchar(160) NOT NULL,
    email      varchar(200) NOT NULL,
    phone      varchar(40),
    role       varchar(64),
    created_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_partner_contact_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT uk_partner_contact_email UNIQUE (tenant_id, partner_id, email)
);

CREATE INDEX idx_partner_contact_partner ON partner_contact (tenant_id, partner_id);
CREATE INDEX idx_partner_contact_email ON partner_contact (tenant_id, lower(email));

CREATE TABLE partner_address (
    id          uuid PRIMARY KEY,
    tenant_id   uuid NOT NULL REFERENCES tenant (id),
    partner_id  uuid NOT NULL,
    type        varchar(16) NOT NULL,
    line1       varchar(200) NOT NULL,
    city        varchar(80)  NOT NULL,
    region      varchar(80),
    country     varchar(2)   NOT NULL,
    postal_code varchar(16),
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT fk_partner_address_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_partner_address_type CHECK (type IN ('FISCAL', 'SHIPPING'))
);

CREATE INDEX idx_partner_address_partner ON partner_address (tenant_id, partner_id, type);

CREATE TABLE end_customer (
    id          uuid PRIMARY KEY,
    tenant_id   uuid NOT NULL REFERENCES tenant (id),
    reseller_id uuid NOT NULL,
    legal_name  varchar(200) NOT NULL,
    tax_id      varchar(32),
    segment     varchar(32),
    country     varchar(2),
    status      varchar(16) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT fk_end_customer_reseller FOREIGN KEY (tenant_id, reseller_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_end_customer_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT uk_end_customer_tax_id UNIQUE (tenant_id, reseller_id, tax_id)
);

CREATE INDEX idx_end_customer_reseller ON end_customer (tenant_id, reseller_id, status);

ALTER TABLE partner_contact ENABLE ROW LEVEL SECURITY;
ALTER TABLE partner_contact FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON partner_contact
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE partner_address ENABLE ROW LEVEL SECURITY;
ALTER TABLE partner_address FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON partner_address
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE end_customer ENABLE ROW LEVEL SECURITY;
ALTER TABLE end_customer FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON end_customer
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
