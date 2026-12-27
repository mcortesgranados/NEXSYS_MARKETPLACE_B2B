-- V13_1: cotizacion versionada e inmutable (WF-23, etapa E7, parte 2 de V13).
-- 1) quote: cotizacion de un partner con numero unico por tenant, moneda, estado y current_version.
-- 2) quote_version: version INMUTABLE (trigger impide cambiar cualquier columna salvo status, que pasa a
--    SUPERSEDED al crear la siguiente); UNIQUE (quote_id, version_number); snapshot_hash SHA-256 del
--    contenido canonico; valid_until = min(price_valid_until de las lineas).
-- 3) quote_line: SKU, cantidad, plazo, precio unitario, descuento (% y monto), impuesto, total,
--    price_calculation_id (calculo que respalda el precio), price_valid_until y la ultima observacion de
--    disponibilidad (atp, observed_at). Desviacion declarada: no hay tabla de snapshot de disponibilidad,
--    se congelan los dos valores observados.
-- RLS ENABLE + FORCE + tenant_isolation en las tres.

CREATE TABLE quote (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenant (id),
    number          integer NOT NULL,
    partner_id      uuid NOT NULL,
    end_customer_id uuid,
    currency        varchar(3) NOT NULL,
    status          varchar(24) NOT NULL DEFAULT 'DRAFT',
    current_version integer NOT NULL,
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0,
    CONSTRAINT fk_quote_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT fk_quote_end_customer FOREIGN KEY (tenant_id, end_customer_id) REFERENCES end_customer (tenant_id, id),
    CONSTRAINT uk_quote_number UNIQUE (tenant_id, number),
    CONSTRAINT uk_quote_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_quote_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_quote_status CHECK (status IN ('DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'SENT', 'ACCEPTED',
                                                  'CONVERTED', 'REJECTED', 'EXPIRED', 'SUPERSEDED', 'CANCELLED')),
    CONSTRAINT chk_quote_version CHECK (current_version > 0)
);

CREATE TABLE quote_version (
    id             uuid PRIMARY KEY,
    tenant_id      uuid NOT NULL REFERENCES tenant (id),
    quote_id       uuid NOT NULL,
    version_number integer NOT NULL,
    status         varchar(16) NOT NULL DEFAULT 'ACTIVE',
    subtotal       numeric(19, 4) NOT NULL,
    discount_total numeric(19, 4) NOT NULL,
    tax_total      numeric(19, 4) NOT NULL,
    total          numeric(19, 4) NOT NULL,
    valid_until    timestamptz NOT NULL,
    snapshot_hash  varchar(64) NOT NULL,
    created_by     uuid,
    created_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT fk_quote_version_quote FOREIGN KEY (tenant_id, quote_id) REFERENCES quote (tenant_id, id),
    CONSTRAINT uk_quote_version UNIQUE (quote_id, version_number),
    CONSTRAINT uk_quote_version_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_quote_version_status CHECK (status IN ('ACTIVE', 'SUPERSEDED')),
    CONSTRAINT chk_quote_version_amounts CHECK (subtotal >= 0 AND discount_total >= 0 AND tax_total >= 0 AND total >= 0)
);

CREATE TABLE quote_line (
    id                      uuid PRIMARY KEY,
    tenant_id               uuid NOT NULL REFERENCES tenant (id),
    quote_version_id        uuid NOT NULL,
    sku_id                  uuid NOT NULL,
    quantity                integer NOT NULL,
    term_months             integer,
    unit_price              numeric(19, 4) NOT NULL,
    discount_percent        numeric(9, 4) NOT NULL DEFAULT 0,
    discount_amount         numeric(19, 4) NOT NULL DEFAULT 0,
    tax_rate                numeric(9, 4) NOT NULL DEFAULT 0,
    tax_amount              numeric(19, 4) NOT NULL DEFAULT 0,
    total                   numeric(19, 4) NOT NULL,
    price_calculation_id    uuid NOT NULL,
    price_valid_until       timestamptz NOT NULL,
    availability_atp        integer,
    availability_observed_at timestamptz,
    CONSTRAINT fk_quote_line_version FOREIGN KEY (tenant_id, quote_version_id) REFERENCES quote_version (tenant_id, id),
    CONSTRAINT chk_quote_line_qty CHECK (quantity > 0),
    CONSTRAINT chk_quote_line_term CHECK (term_months IS NULL OR term_months > 0),
    CONSTRAINT chk_quote_line_amounts CHECK (unit_price >= 0 AND discount_amount >= 0 AND tax_amount >= 0 AND total >= 0)
);

CREATE INDEX idx_quote_line_version ON quote_line (tenant_id, quote_version_id);

ALTER TABLE quote ENABLE ROW LEVEL SECURITY;
ALTER TABLE quote FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON quote
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE quote_version ENABLE ROW LEVEL SECURITY;
ALTER TABLE quote_version FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON quote_version
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE quote_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE quote_line FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON quote_line
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- Una version de cotizacion es inmutable: solo se permite pasar status a SUPERSEDED.
CREATE OR REPLACE FUNCTION quote_version_immutable() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'quote_version es inmutable: no se elimina';
    END IF;
    IF NEW.status <> 'SUPERSEDED' OR NEW.status = OLD.status THEN
        RAISE EXCEPTION 'quote_version es inmutable: solo se permite marcarla SUPERSEDED';
    END IF;
    IF NEW.quote_id <> OLD.quote_id OR NEW.version_number <> OLD.version_number
        OR NEW.subtotal <> OLD.subtotal OR NEW.discount_total <> OLD.discount_total
        OR NEW.tax_total <> OLD.tax_total OR NEW.total <> OLD.total
        OR NEW.valid_until <> OLD.valid_until OR NEW.snapshot_hash <> OLD.snapshot_hash THEN
        RAISE EXCEPTION 'quote_version es inmutable: solo se permite cambiar status a SUPERSEDED';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER quote_version_immutable_trigger
    BEFORE UPDATE OR DELETE ON quote_version
    FOR EACH ROW EXECUTE FUNCTION quote_version_immutable();
