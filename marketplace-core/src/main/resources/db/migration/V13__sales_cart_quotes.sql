-- V13: carrito de venta con recalculo y expiracion (WF-22, etapa E7, parte 1; la parte 2, cotizaciones
-- versionadas de WF-23, ira en V13_1).
-- 1) cart: ACTIVE -> EXPIRED (job cada 15 min) | CONVERTED (lo marcara la cotizacion en WF-23); expires_at
--    configurable (72 h por defecto).
-- 2) cart_line: SKU, cantidad, plazo, price_calculation_id (la linea referencia un PriceCalculation
--    inmutable, nunca copia su logica), precio unitario y total de la linea como espejo del calculo,
--    price_valid_until (copia de calculation.validUntil), status OK | PRICE_EXPIRED y repriced (una
--    linea cuyo precio habia vencido al recalcular, marcada y con calculo nuevo).
-- RLS ENABLE + FORCE + tenant_isolation en las dos tablas.

ALTER TABLE end_customer ADD CONSTRAINT uk_end_customer_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE cart (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    partner_id      uuid NOT NULL,
    end_customer_id uuid,
    currency        varchar(3) NOT NULL,
    status          varchar(16) NOT NULL,
    expires_at      timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0,
    CONSTRAINT fk_cart_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT fk_cart_end_customer FOREIGN KEY (tenant_id, end_customer_id) REFERENCES end_customer (tenant_id, id),
    CONSTRAINT uk_cart_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_cart_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CONVERTED')),
    CONSTRAINT chk_cart_currency CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_cart_expiry ON cart (tenant_id, status, expires_at);

CREATE TABLE cart_line (
    id                   uuid PRIMARY KEY,
    tenant_id            uuid NOT NULL REFERENCES tenant (id),
    cart_id              uuid NOT NULL,
    sku_id               uuid NOT NULL,
    quantity             integer NOT NULL,
    term_months          integer,
    price_calculation_id uuid NOT NULL REFERENCES price_calculation (id),
    unit_price           numeric(19, 4) NOT NULL,
    final_price          numeric(19, 4) NOT NULL,
    price_valid_until    timestamptz NOT NULL,
    status               varchar(16) NOT NULL DEFAULT 'OK',
    repriced             boolean NOT NULL DEFAULT false,
    availability_atp     integer,
    availability_observed_at timestamptz,
    created_at           timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_cart_line_cart FOREIGN KEY (tenant_id, cart_id) REFERENCES cart (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_cart_line_qty CHECK (quantity > 0),
    CONSTRAINT chk_cart_line_term CHECK (term_months IS NULL OR term_months > 0),
    CONSTRAINT chk_cart_line_status CHECK (status IN ('OK', 'PRICE_EXPIRED')),
    CONSTRAINT chk_cart_line_prices CHECK (unit_price >= 0 AND final_price >= 0)
);

CREATE INDEX idx_cart_line_cart ON cart_line (tenant_id, cart_id);

ALTER TABLE cart ENABLE ROW LEVEL SECURITY;
ALTER TABLE cart FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON cart
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE cart_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE cart_line FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON cart_line
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

CREATE OR REPLACE FUNCTION cart_tenants() RETURNS SETOF uuid
    LANGUAGE sql SECURITY DEFINER STABLE
    SET search_path = public AS $$
    SELECT DISTINCT tenant_id FROM cart;
$$;
