-- V15: facturacion (WF-31..WF-33, etapa E9).
-- Documento comercial del marketplace; la factura fiscal y el libro mayor siguen en el ERP.
-- PostgreSQL 15+.

CREATE TABLE invoice (
    id               uuid PRIMARY KEY,
    tenant_id        uuid           NOT NULL REFERENCES tenant (id),
    partner_id       uuid           NOT NULL,
    source_type      varchar(16)    NOT NULL,
    source_id        uuid           NOT NULL,
    order_id         uuid,
    subscription_id  uuid,
    seat_change_id   uuid,
    renewal_id       uuid,
    invoice_number   varchar(32),
    status           varchar(20)    NOT NULL,
    currency         varchar(3)     NOT NULL,
    subtotal         numeric(19, 4) NOT NULL DEFAULT 0,
    tax_total        numeric(19, 4) NOT NULL DEFAULT 0,
    rounding_total   numeric(19, 4) NOT NULL DEFAULT 0,
    total            numeric(19, 4) NOT NULL DEFAULT 0,
    fx_rate          numeric(19, 6) NOT NULL DEFAULT 1,
    fx_rate_date     date,
    fx_source        varchar(80),
    issued_at        timestamptz,
    due_at           date,
    external_ref     varchar(120),
    created_at       timestamptz    NOT NULL,
    updated_at       timestamptz    NOT NULL,
    version          bigint         NOT NULL DEFAULT 0,
    CONSTRAINT uk_invoice_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uk_invoice_number UNIQUE (tenant_id, invoice_number),
    CONSTRAINT fk_invoice_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT fk_invoice_order FOREIGN KEY (tenant_id, order_id) REFERENCES sales_order (tenant_id, id),
    CONSTRAINT chk_invoice_source_type CHECK (source_type IN ('ORDER', 'SUBSCRIPTION', 'SEAT_CHANGE', 'RENEWAL')),
    CONSTRAINT chk_invoice_status CHECK (status IN (
        'DRAFT', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'OVERDUE', 'VOID', 'CREDITED')),
    CONSTRAINT chk_invoice_origin CHECK (
        (source_type = 'ORDER' AND order_id IS NOT NULL AND order_id = source_id
            AND subscription_id IS NULL AND seat_change_id IS NULL AND renewal_id IS NULL)
        OR (source_type = 'SUBSCRIPTION' AND subscription_id IS NOT NULL AND subscription_id = source_id
            AND order_id IS NULL AND seat_change_id IS NULL AND renewal_id IS NULL)
        OR (source_type = 'SEAT_CHANGE' AND seat_change_id IS NOT NULL AND seat_change_id = source_id
            AND order_id IS NULL AND subscription_id IS NULL AND renewal_id IS NULL)
        OR (source_type = 'RENEWAL' AND renewal_id IS NOT NULL AND renewal_id = source_id
            AND order_id IS NULL AND subscription_id IS NULL AND seat_change_id IS NULL)
    ),
    CONSTRAINT chk_invoice_amounts CHECK (subtotal >= 0 AND tax_total >= 0 AND total >= 0),
    CONSTRAINT chk_invoice_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_invoice_fx CHECK (fx_rate > 0)
);

CREATE INDEX idx_invoice_tenant_status ON invoice (tenant_id, status);
CREATE INDEX idx_invoice_partner ON invoice (tenant_id, partner_id);
CREATE INDEX idx_invoice_due ON invoice (tenant_id, due_at) WHERE status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE');
-- VOID libera el origen para emitir una factura nueva; el resto de estados no.
CREATE UNIQUE INDEX uk_invoice_source ON invoice (tenant_id, source_type, source_id)
    WHERE status <> 'VOID';

CREATE TABLE invoice_line (
    id                  uuid PRIMARY KEY,
    tenant_id           uuid           NOT NULL REFERENCES tenant (id),
    invoice_id          uuid           NOT NULL,
    line_no             integer        NOT NULL,
    order_line_id       uuid,
    description         varchar(500)   NOT NULL,
    quantity            integer        NOT NULL,
    unit_price          numeric(19, 4) NOT NULL,
    net_amount          numeric(19, 4) NOT NULL,
    tax_rate            numeric(9, 4)  NOT NULL,
    tax_amount          numeric(19, 4) NOT NULL,
    rounding_adjustment numeric(19, 4) NOT NULL DEFAULT 0,
    total               numeric(19, 4) NOT NULL,
    CONSTRAINT uk_invoice_line_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_invoice_line_invoice FOREIGN KEY (tenant_id, invoice_id)
        REFERENCES invoice (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_invoice_line_number UNIQUE (invoice_id, line_no),
    CONSTRAINT chk_invoice_line_quantity CHECK (quantity > 0),
    CONSTRAINT chk_invoice_line_tax_rate CHECK (tax_rate >= 0 AND tax_rate <= 100),
    CONSTRAINT chk_invoice_line_amounts CHECK (
        unit_price >= 0 AND net_amount >= 0 AND tax_amount >= 0 AND total >= 0)
);

CREATE INDEX idx_invoice_line_invoice ON invoice_line (invoice_id);

CREATE TABLE credit_note (
    id          uuid PRIMARY KEY,
    tenant_id   uuid           NOT NULL REFERENCES tenant (id),
    invoice_id  uuid           NOT NULL,
    reason      varchar(500)   NOT NULL,
    amount      numeric(19, 4) NOT NULL,
    currency    varchar(3)     NOT NULL,
    status      varchar(16)    NOT NULL,
    issued_at   timestamptz    NOT NULL,
    CONSTRAINT uk_credit_note_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_credit_note_invoice FOREIGN KEY (tenant_id, invoice_id)
        REFERENCES invoice (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_credit_note_amount CHECK (amount > 0),
    CONSTRAINT chk_credit_note_currency CHECK (char_length(currency) = 3),
    CONSTRAINT chk_credit_note_status CHECK (status IN ('ISSUED', 'VOID'))
);

CREATE INDEX idx_credit_note_invoice ON credit_note (invoice_id);

CREATE TABLE payment_allocation (
    id                 uuid PRIMARY KEY,
    tenant_id          uuid           NOT NULL REFERENCES tenant (id),
    invoice_id         uuid           NOT NULL,
    payment_reference  varchar(120)   NOT NULL,
    amount             numeric(19, 4) NOT NULL,
    allocated_at       timestamptz    NOT NULL,
    CONSTRAINT uk_payment_allocation_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT uk_payment_allocation_reference UNIQUE (tenant_id, payment_reference),
    CONSTRAINT fk_payment_allocation_invoice FOREIGN KEY (tenant_id, invoice_id)
        REFERENCES invoice (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_payment_allocation_amount CHECK (amount > 0)
);

CREATE INDEX idx_payment_allocation_invoice ON payment_allocation (invoice_id);

-- Numeracion por tenant y ano. Los huecos son aceptables: una transaccion que toma un numero y hace
-- rollback no reutiliza el numero, pero nunca produce duplicados.
CREATE TABLE invoice_sequence (
    tenant_id   uuid    NOT NULL REFERENCES tenant (id),
    year        integer NOT NULL,
    next_value  bigint  NOT NULL,
    PRIMARY KEY (tenant_id, year),
    CONSTRAINT chk_invoice_sequence_year CHECK (year BETWEEN 2000 AND 9999),
    CONSTRAINT chk_invoice_sequence_next CHECK (next_value > 0)
);

ALTER TABLE invoice ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON invoice
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE invoice_line ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice_line FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON invoice_line
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE credit_note ENABLE ROW LEVEL SECURITY;
ALTER TABLE credit_note FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON credit_note
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE payment_allocation ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_allocation FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON payment_allocation
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

ALTER TABLE invoice_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON invoice_sequence
    USING (tenant_id = app_tenant_id())
    WITH CHECK (tenant_id = app_tenant_id());

-- Tenants con facturas, para el job invoice-overdue (mismo patron que credit_tenants de V14_3).
CREATE OR REPLACE FUNCTION invoice_tenants() RETURNS SETOF uuid
    LANGUAGE sql SECURITY DEFINER STABLE
    SET search_path = public AS $$
    SELECT DISTINCT tenant_id FROM invoice;
$$;

-- Vista operativa de cartera. security_invoker: la RLS de invoice, credit_note y payment_allocation se
-- aplica con los privilegios de quien consulta. El servicio de aging usa el reloj inyectable; esta vista
-- es para operacion y reporte con la fecha actual de la base.
CREATE VIEW ar_aging WITH (security_invoker = true) AS
SELECT i.tenant_id,
       i.id AS invoice_id,
       i.partner_id,
       i.currency,
       i.due_at,
       (i.total - COALESCE(p.paid, 0) - COALESCE(c.credited, 0)) AS balance,
       CASE
           WHEN i.total - COALESCE(p.paid, 0) - COALESCE(c.credited, 0) <= 0 THEN 'CURRENT'
           WHEN CURRENT_DATE - i.due_at <= 30 THEN '0-30'
           WHEN CURRENT_DATE - i.due_at <= 60 THEN '31-60'
           WHEN CURRENT_DATE - i.due_at <= 90 THEN '61-90'
           ELSE '90+'
       END AS bucket
FROM invoice i
LEFT JOIN (
    SELECT invoice_id, SUM(amount) AS paid
    FROM payment_allocation
    GROUP BY invoice_id
) p ON p.invoice_id = i.id
LEFT JOIN (
    SELECT invoice_id, SUM(amount) AS credited
    FROM credit_note
    WHERE status = 'ISSUED'
    GROUP BY invoice_id
) c ON c.invoice_id = i.id
WHERE i.status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE');
