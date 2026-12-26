-- V9_2: politicas de descuento y aprobaciones (WF-17, etapa E5, parte 3 de V9).
-- 1) discount_policy: tope maximo de descuento y umbral de aprobacion, acotables por rol, partner y/o
--    fabricante (nulo = cualquier valor); max_discount_percent 0..100 y threshold 0..max.
-- 2) discount_approval: solicitud de aprobacion de un descuento que supera el umbral o el tope, con
--    transiciones PENDING -> APPROVED | REJECTED (409 si ya decidida).
-- 3) price_calculation += requires_approval, effective_cap_percent y discount_cap_applied para que el
--    calculo inmutable deje constancia de la decision del paso 4 (DISCOUNT_CAP).
-- RLS ENABLE + FORCE + tenant_isolation en las dos tablas nuevas.

CREATE TABLE discount_policy (
    id                        uuid PRIMARY KEY,
    tenant_id                 uuid NOT NULL REFERENCES tenant (id),
    role                      varchar(32),
    partner_id                uuid,
    manufacturer_id           uuid,
    max_discount_percent      numeric(9, 4) NOT NULL,
    approval_threshold_percent numeric(9, 4) NOT NULL,
    active                    boolean NOT NULL DEFAULT true,
    created_at                timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_discount_policy_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_discount_policy_max CHECK (max_discount_percent >= 0 AND max_discount_percent <= 100),
    CONSTRAINT chk_discount_policy_threshold CHECK (approval_threshold_percent >= 0
        AND approval_threshold_percent <= max_discount_percent)
);

CREATE INDEX idx_discount_policy_active ON discount_policy (tenant_id, active);

CREATE TABLE discount_approval (
    id                        uuid PRIMARY KEY,
    tenant_id                 uuid NOT NULL REFERENCES tenant (id),
    price_calculation_id      uuid NOT NULL REFERENCES price_calculation (id),
    partner_id                uuid NOT NULL,
    sku_id                    uuid NOT NULL,
    requested_discount_percent numeric(9, 4) NOT NULL,
    allowed_discount_percent  numeric(9, 4) NOT NULL,
    status                    varchar(16) NOT NULL,
    requested_by              uuid,
    requested_at              timestamptz NOT NULL DEFAULT now(),
    decided_by                uuid,
    decided_at                timestamptz,
    reason                    varchar(500),
    version                   bigint NOT NULL DEFAULT 0,
    CONSTRAINT fk_discount_approval_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_discount_approval_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_discount_approval_decided CHECK (
        (status = 'PENDING' AND decided_at IS NULL AND decided_by IS NULL)
        OR (status <> 'PENDING' AND decided_at IS NOT NULL AND decided_by IS NOT NULL)),
    CONSTRAINT chk_discount_approval_percents CHECK (requested_discount_percent >= 0
        AND allowed_discount_percent >= 0 AND requested_discount_percent <= 100 AND allowed_discount_percent <= 100)
);

CREATE INDEX idx_discount_approval_calc ON discount_approval (tenant_id, price_calculation_id);
CREATE INDEX idx_discount_approval_status ON discount_approval (tenant_id, status, requested_at);

ALTER TABLE discount_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE discount_policy FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON discount_policy
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE discount_approval ENABLE ROW LEVEL SECURITY;
ALTER TABLE discount_approval FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON discount_approval
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE price_calculation ADD COLUMN requires_approval boolean NOT NULL DEFAULT false;
ALTER TABLE price_calculation ADD COLUMN effective_cap_percent numeric(9, 4);
ALTER TABLE price_calculation ADD COLUMN discount_cap_applied boolean NOT NULL DEFAULT false;
