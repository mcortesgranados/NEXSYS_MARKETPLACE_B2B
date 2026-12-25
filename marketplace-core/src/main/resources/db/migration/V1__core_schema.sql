-- Fase 1: fundaciones comerciales del Marketplace B2B.
-- PostgreSQL 15+.

CREATE TABLE tenant (
    id          uuid PRIMARY KEY,
    code        varchar(32)  NOT NULL UNIQUE,
    name        varchar(160) NOT NULL,
    type        varchar(32)  NOT NULL,
    status      varchar(32)  NOT NULL,
    currency    varchar(3)   NOT NULL,
    timezone    varchar(64)  NOT NULL,
    created_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 0,
    CONSTRAINT chk_tenant_currency CHECK (char_length(currency) = 3)
);

CREATE TABLE partner (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    code            varchar(32)  NOT NULL,
    legal_name      varchar(200) NOT NULL,
    type            varchar(32)  NOT NULL,
    tier            varchar(32)  NOT NULL,
    status          varchar(32)  NOT NULL,
    credit_limit    numeric(19, 4) NOT NULL DEFAULT 0,
    credit_currency varchar(3)   NOT NULL,
    created_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT uk_partner_tenant_code UNIQUE (tenant_id, code),
    CONSTRAINT chk_partner_credit_limit CHECK (credit_limit >= 0),
    CONSTRAINT chk_partner_credit_currency CHECK (char_length(credit_currency) = 3)
);

CREATE INDEX idx_partner_tenant_status ON partner (tenant_id, status);

CREATE TABLE product (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    manufacturer_id uuid NOT NULL,
    category_id     uuid,
    type            varchar(32)  NOT NULL,
    status          varchar(32)  NOT NULL,
    name            varchar(200) NOT NULL,
    description     text,
    created_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 0
);

CREATE INDEX idx_product_tenant_status ON product (tenant_id, status);

CREATE TABLE sku (
    id              uuid PRIMARY KEY,
    product_id      uuid NOT NULL REFERENCES product (id) ON DELETE CASCADE,
    sku_code        varchar(64)  NOT NULL UNIQUE,
    name            varchar(200) NOT NULL,
    status          varchar(32)  NOT NULL,
    term_months     integer,
    created_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT chk_sku_term_months CHECK (term_months IS NULL OR term_months > 0)
);

CREATE INDEX idx_sku_product ON sku (product_id);

CREATE TABLE price_list (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    manufacturer_id uuid NOT NULL,
    name            varchar(160) NOT NULL,
    currency        varchar(3)   NOT NULL,
    valid_from      date         NOT NULL,
    valid_to        date,
    status          varchar(32)  NOT NULL,
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT chk_price_list_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_price_list_validity CHECK (valid_to IS NULL OR valid_to >= valid_from)
);

CREATE INDEX idx_price_list_tenant_status ON price_list (tenant_id, status);

CREATE TABLE price_list_item (
    id              uuid PRIMARY KEY,
    price_list_id   uuid NOT NULL REFERENCES price_list (id) ON DELETE CASCADE,
    sku_id          uuid NOT NULL REFERENCES sku (id),
    list_price      numeric(19, 4) NOT NULL,
    minimum_quantity integer NOT NULL DEFAULT 1,
    term_months     integer,
    CONSTRAINT chk_pli_price CHECK (list_price >= 0),
    CONSTRAINT chk_pli_min_qty CHECK (minimum_quantity > 0),
    CONSTRAINT chk_pli_term CHECK (term_months IS NULL OR term_months > 0)
);

CREATE INDEX idx_pli_price_list ON price_list_item (price_list_id);
CREATE INDEX idx_pli_sku ON price_list_item (sku_id);

CREATE TABLE audit_event (
    id              uuid PRIMARY KEY,
    tenant_id       uuid,
    actor_id        uuid,
    action          varchar(100) NOT NULL,
    resource_type   varchar(80)  NOT NULL,
    resource_id     uuid,
    before_json     jsonb,
    after_json      jsonb,
    ip              varchar(64),
    correlation_id  uuid,
    occurred_at     timestamptz NOT NULL
);

CREATE INDEX idx_audit_tenant_time ON audit_event (tenant_id, occurred_at DESC);

CREATE TABLE outbox_event (
    id              uuid PRIMARY KEY,
    aggregate_type  varchar(80)  NOT NULL,
    aggregate_id    uuid         NOT NULL,
    event_type      varchar(120) NOT NULL,
    payload         jsonb        NOT NULL,
    occurred_at     timestamptz  NOT NULL,
    published_at    timestamptz,
    status          varchar(32)  NOT NULL,
    retry_count     integer      NOT NULL DEFAULT 0
);

CREATE INDEX idx_outbox_status_time ON outbox_event (status, occurred_at);
