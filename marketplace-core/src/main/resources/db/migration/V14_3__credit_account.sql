-- V14_3: libro de cupo de credito por partner y moneda (WF-27, P-17).
-- Pertenece al contexto ordering (mismo dueno que la orden). Una cuenta por (tenant, partner, moneda);
-- reserved_amount = cupo comprometido por ordenes confirmadas sin facturar; consumed_amount = facturado
-- pendiente de pago. El CHECK impide confirmar por encima del cupo incluso si el codigo fallara.
-- PostgreSQL 15+.

CREATE TABLE credit_account (
    id               uuid PRIMARY KEY,
    tenant_id        uuid           NOT NULL REFERENCES tenant (id),
    partner_id       uuid           NOT NULL,
    currency         varchar(3)     NOT NULL,
    limit_amount     numeric(19, 4) NOT NULL DEFAULT 0,
    reserved_amount  numeric(19, 4) NOT NULL DEFAULT 0,
    consumed_amount  numeric(19, 4) NOT NULL DEFAULT 0,
    version          bigint         NOT NULL DEFAULT 0,
    created_at       timestamptz    NOT NULL,
    updated_at       timestamptz    NOT NULL,
    CONSTRAINT uk_credit_account UNIQUE (tenant_id, partner_id, currency),
    CONSTRAINT uk_credit_account_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_credit_account_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_credit_account_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_credit_account_amounts CHECK (
        limit_amount >= 0 AND reserved_amount >= 0 AND consumed_amount >= 0
        AND reserved_amount + consumed_amount <= limit_amount)
);

CREATE INDEX idx_credit_account_partner ON credit_account (tenant_id, partner_id);

ALTER TABLE credit_account ENABLE ROW LEVEL SECURITY;
ALTER TABLE credit_account FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON credit_account
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- Proyeccion de lectura de la exposicion del partner (P-17, 02 §4.2): cupo usado y disponible.
-- security_invoker: la vista corre con los privilegios de quien consulta, de modo que la RLS de
-- credit_account se aplica igual que en la tabla.
CREATE VIEW credit_exposure WITH (security_invoker = true) AS
    SELECT tenant_id,
           partner_id,
           currency,
           limit_amount,
           reserved_amount,
           consumed_amount,
           (reserved_amount + consumed_amount) AS used_amount,
           (limit_amount - reserved_amount - consumed_amount) AS available_amount
    FROM credit_account;

-- Tenants con libro de cupo, para el job reconcile-credit (mismo patron que quote_tenants de V13_2).
CREATE OR REPLACE FUNCTION credit_tenants() RETURNS SETOF uuid
    LANGUAGE sql SECURITY DEFINER STABLE
    SET search_path = public AS $$
    SELECT DISTINCT tenant_id FROM credit_account;
$$;
