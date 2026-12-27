-- V11: moneda, tasas de cambio e impuestos (WF-18, etapa E5, cierre).
-- Tablas de referencia GLOBALES (no por tenant, sin RLS, igual que manufacturer): las mantiene la
-- plataforma y la aplicacion solo las lee.
-- 1) currency_config: unidades menores (escala) por moneda y vigencia; ISO 4217 (COP/USD/EUR 2, JPY 0).
-- 2) fx_rate: tasa base -> quote por fecha (6 decimales) con fuente registrada; unica por (base, quote,
--    rate_date, source).
-- 3) tax_rate: tasa por pais y tax_category con vigencia [valid_from, valid_to] (EXEMPT se trata en codigo
--    como 0 % aun sin fila).
-- Semilla: COP/USD/EUR/JPY, USD->COP 4000.000000 (2026-01-01), CO STANDARD 19 %, CO REDUCED 5 %.

CREATE TABLE currency_config (
    currency    varchar(3) NOT NULL,
    minor_units integer NOT NULL,
    valid_from  date NOT NULL,
    valid_to    date,
    PRIMARY KEY (currency, valid_from),
    CONSTRAINT chk_currency_config_units CHECK (minor_units BETWEEN 0 AND 4),
    CONSTRAINT chk_currency_config_valid CHECK (valid_to IS NULL OR valid_to >= valid_from)
);

CREATE TABLE fx_rate (
    id         uuid PRIMARY KEY,
    base       varchar(3) NOT NULL,
    quote      varchar(3) NOT NULL,
    rate       numeric(19, 6) NOT NULL,
    rate_date  date NOT NULL,
    source     varchar(80) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_fx_rate_rate CHECK (rate > 0),
    CONSTRAINT chk_fx_rate_pair CHECK (base <> quote),
    CONSTRAINT uk_fx_rate UNIQUE (base, quote, rate_date, source)
);

CREATE INDEX idx_fx_rate_lookup ON fx_rate (base, quote, rate_date DESC);

CREATE TABLE tax_rate (
    id           uuid PRIMARY KEY,
    country      varchar(2) NOT NULL,
    tax_category varchar(32) NOT NULL,
    rate         numeric(9, 4) NOT NULL,
    valid_from   date NOT NULL,
    valid_to     date,
    CONSTRAINT chk_tax_rate_rate CHECK (rate >= 0 AND rate <= 100),
    CONSTRAINT chk_tax_rate_valid CHECK (valid_to IS NULL OR valid_to >= valid_from),
    CONSTRAINT uk_tax_rate UNIQUE (country, tax_category, valid_from)
);

CREATE INDEX idx_tax_rate_lookup ON tax_rate (country, tax_category, valid_from DESC);

INSERT INTO currency_config (currency, minor_units, valid_from, valid_to) VALUES
    ('COP', 2, DATE '2020-01-01', NULL),
    ('USD', 2, DATE '2020-01-01', NULL),
    ('EUR', 2, DATE '2020-01-01', NULL),
    ('JPY', 0, DATE '2020-01-01', NULL)
ON CONFLICT (currency, valid_from) DO NOTHING;

INSERT INTO fx_rate (id, base, quote, rate, rate_date, source) VALUES
    ('f0000000-0000-4000-8000-000000000001', 'USD', 'COP', 4000.000000, DATE '2026-01-01', 'SEED-DEMO')
ON CONFLICT (id) DO NOTHING;

INSERT INTO tax_rate (id, country, tax_category, rate, valid_from, valid_to) VALUES
    ('f1000000-0000-4000-8000-000000000001', 'CO', 'STANDARD', 19.0000, DATE '2020-01-01', NULL),
    ('f1000000-0000-4000-8000-000000000002', 'CO', 'REDUCED', 5.0000, DATE '2020-01-01', NULL),
    ('f1000000-0000-4000-8000-000000000003', 'CO', 'EXEMPT', 0.0000, DATE '2020-01-01', NULL)
ON CONFLICT (id) DO NOTHING;
