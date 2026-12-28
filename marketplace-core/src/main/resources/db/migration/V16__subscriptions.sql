-- V16: suscripciones, cambios de asientos, entitlement, renovaciones y compromisos (E10: WF-34..WF-37).
-- PostgreSQL 15+. Todas las tablas llevan tenant_id y RLS ENABLE + FORCE con la politica tenant_isolation.

CREATE TABLE subscription (
    id                             uuid PRIMARY KEY,
    tenant_id                      uuid NOT NULL REFERENCES tenant (id),
    partner_id                     uuid NOT NULL,
    end_customer_id                uuid,
    sku_id                         uuid NOT NULL,
    quantity                       integer NOT NULL,
    term_months                    integer NOT NULL,
    start_date                     date NOT NULL,
    end_date                       date NOT NULL,
    auto_renew                     boolean NOT NULL DEFAULT true,
    status                         varchar(24) NOT NULL,
    status_reason                  varchar(500),
    manufacturer_subscription_id   varchar(120),
    price_calculation_id           uuid,
    currency                       varchar(3) NOT NULL,
    unit_price                     numeric(19,4) NOT NULL,
    provisioning_attempts          integer NOT NULL DEFAULT 0,
    last_provisioning_error        varchar(500),
    next_provisioning_attempt_at   timestamptz,
    cancelled_at                   timestamptz,
    cancellation_reason            varchar(500),
    created_at                     timestamptz NOT NULL,
    updated_at                     timestamptz NOT NULL,
    version                        bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_subscription_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT fk_subscription_partner FOREIGN KEY (tenant_id, partner_id) REFERENCES partner (tenant_id, id),
    CONSTRAINT chk_subscription_quantity CHECK (quantity >= 0),
    CONSTRAINT chk_subscription_term CHECK (term_months > 0),
    CONSTRAINT chk_subscription_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_subscription_unit_price CHECK (unit_price >= 0),
    CONSTRAINT chk_subscription_attempts CHECK (provisioning_attempts >= 0),
    CONSTRAINT chk_subscription_status CHECK (status IN ('DRAFT', 'PROVISIONING', 'ACTIVE', 'PAST_DUE', 'SUSPENDED',
                                                         'CANCELLED', 'EXPIRED', 'PROVISIONING_FAILED'))
);

-- Un fabricante no puede tener dos suscripciones activas con el mismo id (WF-35).
CREATE UNIQUE INDEX uk_subscription_manufacturer ON subscription (tenant_id, manufacturer_subscription_id)
    WHERE manufacturer_subscription_id IS NOT NULL;
CREATE INDEX idx_subscription_tenant_status ON subscription (tenant_id, status);
CREATE INDEX idx_subscription_provisioning ON subscription (tenant_id, next_provisioning_attempt_at)
    WHERE status = 'PROVISIONING';

CREATE TABLE seat_change (
    id                uuid PRIMARY KEY,
    tenant_id         uuid NOT NULL REFERENCES tenant (id),
    subscription_id   uuid NOT NULL,
    seat_change_id    uuid NOT NULL,
    effective_date    date NOT NULL,
    delta             integer NOT NULL,
    quantity_before   integer NOT NULL,
    quantity_after    integer NOT NULL,
    proration_amount  numeric(19,4) NOT NULL,
    currency          varchar(3) NOT NULL,
    status            varchar(16) NOT NULL,
    created_at        timestamptz NOT NULL,
    CONSTRAINT fk_seat_change_subscription FOREIGN KEY (tenant_id, subscription_id)
        REFERENCES subscription (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_seat_change_request UNIQUE (tenant_id, subscription_id, seat_change_id),
    CONSTRAINT chk_seat_change_after CHECK (quantity_after >= 0),
    CONSTRAINT chk_seat_change_before CHECK (quantity_before >= 0),
    CONSTRAINT chk_seat_change_status CHECK (status IN ('APPLIED'))
);
CREATE INDEX idx_seat_change_subscription ON seat_change (tenant_id, subscription_id, effective_date);

CREATE TABLE entitlement (
    id                             uuid PRIMARY KEY,
    tenant_id                      uuid NOT NULL REFERENCES tenant (id),
    subscription_id                uuid NOT NULL,
    manufacturer_entitlement_id    varchar(120) NOT NULL,
    seats                          integer NOT NULL,
    status                         varchar(16) NOT NULL,
    activated_at                   timestamptz,
    expires_at                     timestamptz,
    created_at                     timestamptz NOT NULL,
    updated_at                     timestamptz NOT NULL,
    CONSTRAINT fk_entitlement_subscription FOREIGN KEY (tenant_id, subscription_id)
        REFERENCES subscription (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_entitlement_subscription UNIQUE (tenant_id, subscription_id),
    CONSTRAINT uk_entitlement_manufacturer UNIQUE (tenant_id, manufacturer_entitlement_id),
    CONSTRAINT chk_entitlement_seats CHECK (seats >= 0),
    CONSTRAINT chk_entitlement_status CHECK (status IN ('RECEIVED', 'ACTIVE', 'REVOKED', 'EXPIRED'))
);

CREATE TABLE renewal (
    id                     uuid PRIMARY KEY,
    tenant_id              uuid NOT NULL REFERENCES tenant (id),
    subscription_id        uuid NOT NULL,
    due_date               date NOT NULL,
    status                 varchar(20) NOT NULL,
    currency               varchar(3) NOT NULL,
    amount                 numeric(19,4),
    price_calculation_id   uuid,
    created_at             timestamptz NOT NULL,
    updated_at             timestamptz NOT NULL,
    completed_at           timestamptz,
    CONSTRAINT fk_renewal_subscription FOREIGN KEY (tenant_id, subscription_id)
        REFERENCES subscription (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_renewal_due UNIQUE (subscription_id, due_date),
    CONSTRAINT chk_renewal_status CHECK (status IN ('SCHEDULED', 'QUOTED', 'PENDING_PAYMENT', 'RENEWED', 'FAILED', 'LAPSED')),
    CONSTRAINT chk_renewal_amount CHECK (amount IS NULL OR amount >= 0)
);
CREATE INDEX idx_renewal_tenant_status ON renewal (tenant_id, status, due_date);

CREATE TABLE commitment_consumption (
    id                uuid PRIMARY KEY,
    tenant_id         uuid NOT NULL REFERENCES tenant (id),
    subscription_id   uuid NOT NULL,
    period_start      date NOT NULL,
    period_end        date NOT NULL,
    months            integer NOT NULL,
    seats             integer NOT NULL,
    amount            numeric(19,4) NOT NULL,
    currency          varchar(3) NOT NULL,
    created_at        timestamptz NOT NULL,
    CONSTRAINT fk_consumption_subscription FOREIGN KEY (tenant_id, subscription_id)
        REFERENCES subscription (tenant_id, id) ON DELETE CASCADE,
    CONSTRAINT uk_consumption_period UNIQUE (subscription_id, period_start),
    CONSTRAINT chk_consumption_period CHECK (period_end >= period_start),
    CONSTRAINT chk_consumption_months CHECK (months > 0),
    CONSTRAINT chk_consumption_amount CHECK (amount >= 0)
);

-- Los jobs (renewal-due, reconcile-entitlements, reintentos de aprovisionamiento) recorren tenants:
-- esta funcion devuelve solo los identificadores para que el job abra el ambito de cada uno.
CREATE OR REPLACE FUNCTION subscription_tenants()
RETURNS SETOF uuid
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT DISTINCT tenant_id FROM subscription
$$;

-- RLS: misma politica que V3/V14 (app_tenant_id() sale de set_config('app.tenant_id', ?, true)).
DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['subscription', 'seat_change', 'entitlement', 'renewal', 'commitment_consumption']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY tenant_isolation ON %I USING (tenant_id = app_tenant_id()) WITH CHECK (tenant_id = app_tenant_id())', t);
    END LOOP;
END
$$;
