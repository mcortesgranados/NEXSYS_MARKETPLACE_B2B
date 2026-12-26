-- V1_1: clave compuesta (tenant_id, id) de partner (WF-05/WF-07/WF-08).
-- Las FKs compuestas de V4 (manufacturer_authorization, certification), V5 (partner padre, partner_contact,
-- partner_address, end_customer), V6 (contract) y V14 (sales_order) referencian partner (tenant_id, id);
-- la restriccion tiene que existir antes de V4. V14 la creaba al final, asi que en una base nueva V4
-- fallaba ("there is no unique constraint matching given keys for referenced table partner").
-- El bloque es idempotente para las bases donde V14 ya la habia creado.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'uk_partner_tenant_id'
          AND conrelid = 'partner'::regclass
    ) THEN
        ALTER TABLE partner ADD CONSTRAINT uk_partner_tenant_id UNIQUE (tenant_id, id);
    END IF;
END
$$;
