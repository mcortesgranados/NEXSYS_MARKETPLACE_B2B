-- V9: motor de precios (WF-15, etapa E5, parte 1; la parte 2, price_rule y publicacion versionada, va en V9_1).
-- 1) price_list += contract_id (lista de contrato), partner_tier (lista por tier) e is_public (lista publica):
--    son los tres escalones de PriceListResolver (05 §4.2 paso 1).
-- 2) price_list_item += price_basis (PER_UNIT / PER_SEAT / PER_TERM) y priority: base del precio (paso 2).
-- 3) price_calculation: registro INMUTABLE (sin UPDATE ni DELETE, trigger) con el desglose, la version de la
--    lista usada, inputs_hash, calculated_at, as_of y valid_until; RLS ENABLE + FORCE + tenant_isolation.

ALTER TABLE price_list ADD COLUMN contract_id uuid;
ALTER TABLE price_list ADD COLUMN partner_tier varchar(32);
ALTER TABLE price_list ADD COLUMN is_public boolean NOT NULL DEFAULT false;
ALTER TABLE price_list ADD CONSTRAINT fk_price_list_contract
    FOREIGN KEY (tenant_id, contract_id) REFERENCES contract (tenant_id, id);
ALTER TABLE price_list ADD CONSTRAINT chk_price_list_tier
    CHECK (partner_tier IS NULL OR char_length(partner_tier) BETWEEN 1 AND 32);

ALTER TABLE price_list_item ADD COLUMN price_basis varchar(16) NOT NULL DEFAULT 'PER_UNIT';
ALTER TABLE price_list_item ADD COLUMN priority integer NOT NULL DEFAULT 0;
ALTER TABLE price_list_item ADD CONSTRAINT chk_pli_price_basis
    CHECK (price_basis IN ('PER_UNIT', 'PER_SEAT', 'PER_TERM'));
ALTER TABLE price_list_item ADD CONSTRAINT chk_pli_priority CHECK (priority >= 0);

CREATE INDEX idx_price_list_resolution ON price_list (tenant_id, manufacturer_id, status, valid_from, valid_to);
CREATE INDEX idx_pli_lookup ON price_list_item (tenant_id, price_list_id, sku_id, minimum_quantity);

CREATE TABLE price_calculation (
    id                 uuid PRIMARY KEY,
    tenant_id          uuid NOT NULL REFERENCES tenant (id),
    partner_id         uuid NOT NULL,
    sku_id             uuid NOT NULL,
    quantity           integer NOT NULL,
    term_months        integer,
    currency           varchar(3) NOT NULL,
    base_price         numeric(19, 4) NOT NULL,
    discount_total     numeric(19, 4) NOT NULL,
    final_price        numeric(19, 4) NOT NULL,
    breakdown_json     jsonb NOT NULL,
    price_list_id      uuid,
    price_list_version bigint,
    inputs_hash        varchar(64) NOT NULL,
    calculated_at      timestamptz NOT NULL,
    as_of              date NOT NULL,
    valid_until        timestamptz,
    CONSTRAINT fk_price_calculation_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT fk_price_calculation_sku FOREIGN KEY (tenant_id, sku_id) REFERENCES sku (tenant_id, id),
    CONSTRAINT chk_price_calculation_quantity CHECK (quantity > 0),
    CONSTRAINT chk_price_calculation_term CHECK (term_months IS NULL OR term_months > 0),
    CONSTRAINT chk_price_calculation_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_price_calculation_amounts CHECK (base_price >= 0 AND discount_total >= 0 AND final_price >= 0),
    CONSTRAINT chk_price_calculation_hash CHECK (char_length(inputs_hash) = 64)
);

CREATE INDEX idx_price_calculation_tenant ON price_calculation (tenant_id, sku_id, calculated_at DESC);
CREATE INDEX idx_price_calculation_hash ON price_calculation (tenant_id, sku_id, inputs_hash);

ALTER TABLE price_calculation ENABLE ROW LEVEL SECURITY;
ALTER TABLE price_calculation FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON price_calculation
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- Inmutabilidad (02 §6, 05 §4.2 paso 7): un calculo emitido no se edita ni se borra.
CREATE OR REPLACE FUNCTION price_calculation_immutable() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'price_calculation es inmutable: % no permitido', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER price_calculation_no_update_delete
    BEFORE UPDATE OR DELETE ON price_calculation
    FOR EACH ROW EXECUTE FUNCTION price_calculation_immutable();
