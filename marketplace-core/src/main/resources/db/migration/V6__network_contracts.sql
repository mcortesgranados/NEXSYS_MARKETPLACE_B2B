-- V6: red comercial, contratos, reglas y compromisos (WF-08, etapa E2).
-- contract (marco/promocion/empresa/gobierno), contract_rule (descuento, lista de precios, plazo, compromiso,
-- territorio; scope por especificidad) y contract_commitment (minimos por periodo con consumo acumulado).
-- RLS ENABLE + FORCE + tenant_isolation en las tres; FK compuestas al partner y al fabricante del tenant.

CREATE TABLE contract (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    partner_id      uuid NOT NULL,
    manufacturer_id uuid NOT NULL REFERENCES manufacturer (id),
    code            varchar(32)  NOT NULL,
    type            varchar(16)  NOT NULL,
    status          varchar(16)  NOT NULL,
    currency        varchar(3)   NOT NULL,
    valid_from      date         NOT NULL,
    valid_to        date         NOT NULL,
    payment_terms   integer      NOT NULL DEFAULT 0,
    credit_limit    numeric(19, 4) NOT NULL DEFAULT 0,
    auto_renew      boolean      NOT NULL DEFAULT false,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_contract_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT uk_contract_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_contract_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_contract_type CHECK (type IN ('FRAMEWORK', 'PROMOTION', 'ENTERPRISE', 'GOVERNMENT')),
    CONSTRAINT chk_contract_status CHECK (status IN ('DRAFT', 'ACTIVE', 'SUSPENDED', 'EXPIRED', 'TERMINATED')),
    CONSTRAINT chk_contract_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_contract_validity CHECK (valid_to > valid_from),
    CONSTRAINT chk_contract_payment_terms CHECK (payment_terms >= 0),
    CONSTRAINT chk_contract_credit_limit CHECK (credit_limit >= 0)
);

CREATE INDEX idx_contract_lookup ON contract (tenant_id, partner_id, manufacturer_id, status, valid_to);

CREATE TABLE contract_rule (
    id          uuid PRIMARY KEY,
    tenant_id   uuid NOT NULL REFERENCES tenant (id),
    contract_id uuid NOT NULL,
    rule_type   varchar(16) NOT NULL,
    scope       varchar(16) NOT NULL DEFAULT 'MANUFACTURER',
    scope_ref   uuid,
    value_json  jsonb       NOT NULL,
    priority    integer     NOT NULL DEFAULT 100,
    stackable   boolean     NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT fk_contract_rule_contract FOREIGN KEY (tenant_id, contract_id) REFERENCES contract (tenant_id, id),
    CONSTRAINT uk_contract_rule_priority UNIQUE (tenant_id, contract_id, rule_type, priority),
    CONSTRAINT chk_contract_rule_type CHECK (rule_type IN ('DISCOUNT', 'PRICE_LIST', 'PAYMENT_TERM', 'COMMITMENT', 'TERRITORY')),
    CONSTRAINT chk_contract_rule_scope CHECK (scope IN ('SKU', 'PRODUCT', 'CATEGORY', 'MANUFACTURER')),
    CONSTRAINT chk_contract_rule_scope_ref CHECK (scope = 'MANUFACTURER' OR scope_ref IS NOT NULL),
    CONSTRAINT chk_contract_rule_priority CHECK (priority BETWEEN 0 AND 1000)
);

CREATE INDEX idx_contract_rule_contract ON contract_rule (tenant_id, contract_id, priority);

CREATE TABLE contract_commitment (
    id                uuid PRIMARY KEY,
    tenant_id         uuid NOT NULL REFERENCES tenant (id),
    contract_id       uuid NOT NULL,
    period_start      date         NOT NULL,
    period_end        date         NOT NULL,
    minimum_quantity  integer,
    minimum_amount    numeric(19, 4),
    currency          varchar(3)   NOT NULL,
    consumed_quantity integer      NOT NULL DEFAULT 0,
    consumed_amount   numeric(19, 4) NOT NULL DEFAULT 0,
    status            varchar(16)  NOT NULL DEFAULT 'OPEN',
    created_at        timestamptz  NOT NULL DEFAULT now(),
    version           bigint       NOT NULL DEFAULT 0,
    CONSTRAINT fk_contract_commitment_contract FOREIGN KEY (tenant_id, contract_id) REFERENCES contract (tenant_id, id),
    CONSTRAINT uk_contract_commitment_period UNIQUE (tenant_id, contract_id, period_start),
    CONSTRAINT chk_contract_commitment_period CHECK (period_end > period_start),
    CONSTRAINT chk_contract_commitment_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_contract_commitment_minimum CHECK (minimum_quantity IS NOT NULL OR minimum_amount IS NOT NULL),
    CONSTRAINT chk_contract_commitment_consumed CHECK (consumed_quantity >= 0 AND consumed_amount >= 0),
    CONSTRAINT chk_contract_commitment_status CHECK (status IN ('OPEN', 'MET', 'MISSED', 'CLOSED'))
);

CREATE INDEX idx_contract_commitment_contract ON contract_commitment (tenant_id, contract_id, period_start);

ALTER TABLE contract ENABLE ROW LEVEL SECURITY;
ALTER TABLE contract FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON contract
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE contract_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE contract_rule FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON contract_rule
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE contract_commitment ENABLE ROW LEVEL SECURITY;
ALTER TABLE contract_commitment FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON contract_commitment
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
