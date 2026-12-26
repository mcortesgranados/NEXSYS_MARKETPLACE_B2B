-- V9_1: reglas de precio y versionado de listas (WF-16, etapa E5, parte 2 de V9).
-- 1) price_list.revision: version de negocio de la lista publicada (la primera es 1; revisar una lista
--    publicada crea un DRAFT con revision + 1 y la anterior pasa a INACTIVE). price_calculation guarda la
--    revision usada en price_list_version.
-- 2) price_rule: reglas de la lista (VOLUME, PARTNER_TIER, PROMOTION, CONTRACT, DEAL) con ambito
--    SKU/PRODUCT/CATEGORY/MANUFACTURER, ajuste PERCENT o FIXED, prioridad 0..1000, stackable, condiciones
--    JSON ({"minQuantity": N} para reglas de volumen) y vigencia opcional; RLS ENABLE + FORCE + tenant_isolation.

ALTER TABLE price_list ADD COLUMN revision integer NOT NULL DEFAULT 1;
ALTER TABLE price_list ADD CONSTRAINT chk_price_list_revision CHECK (revision >= 1);

CREATE TABLE price_rule (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    price_list_id   uuid NOT NULL,
    rule_type       varchar(32) NOT NULL,
    scope           varchar(16) NOT NULL,
    scope_ref       uuid,
    conditions_json jsonb,
    adjustment_type varchar(16) NOT NULL,
    adjustment_value numeric(19, 4) NOT NULL,
    priority        integer NOT NULL DEFAULT 100,
    stackable       boolean NOT NULL DEFAULT true,
    valid_from      date,
    valid_to        date,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_price_rule_list FOREIGN KEY (tenant_id, price_list_id)
        REFERENCES price_list (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_price_rule_type CHECK (rule_type IN ('VOLUME', 'PARTNER_TIER', 'PROMOTION', 'CONTRACT', 'DEAL')),
    CONSTRAINT chk_price_rule_scope CHECK (scope IN ('SKU', 'PRODUCT', 'CATEGORY', 'MANUFACTURER')),
    CONSTRAINT chk_price_rule_scope_ref CHECK (scope = 'MANUFACTURER' OR scope_ref IS NOT NULL),
    CONSTRAINT chk_price_rule_adjustment CHECK (adjustment_type IN ('PERCENT', 'FIXED')),
    CONSTRAINT chk_price_rule_value CHECK (adjustment_value >= 0),
    CONSTRAINT chk_price_rule_percent CHECK (adjustment_type <> 'PERCENT' OR adjustment_value <= 100),
    CONSTRAINT chk_price_rule_priority CHECK (priority BETWEEN 0 AND 1000),
    CONSTRAINT chk_price_rule_validity CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to >= valid_from)
);

CREATE INDEX idx_price_rule_list ON price_rule (tenant_id, price_list_id);
CREATE INDEX idx_price_rule_scope ON price_rule (tenant_id, price_list_id, scope, scope_ref);

ALTER TABLE price_rule ENABLE ROW LEVEL SECURITY;
ALTER TABLE price_rule FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON price_rule
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());
