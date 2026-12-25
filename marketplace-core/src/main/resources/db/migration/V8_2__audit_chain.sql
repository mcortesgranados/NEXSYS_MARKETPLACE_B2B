-- V8_2: auditoria integra encadenada (WF-14, parte 3 de E4).
-- 1) audit_chain_head solo puede avanzar: el trigger rechaza rebobinar last_sequence, cambiar de tenant
--    o borrar la cabeza (limite de truncamiento de 05 §7.3: la prueba externa es la exportacion WORM).
-- 2) Indice para GET /api/v1/audit-events?resourceType=&resourceId=.
-- 3) Directorio de tenants con eventos para el job diario audit-chain-verify: solo devuelve tenant_id
--    que ya constan en audit_event (no abre lectura de datos entre tenants).
-- PostgreSQL 15+.

CREATE OR REPLACE FUNCTION audit_chain_head_monotonic()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'audit_chain_head no admite DELETE (tenant %)', OLD.tenant_id;
    END IF;
    IF NEW.tenant_id <> OLD.tenant_id THEN
        RAISE EXCEPTION 'audit_chain_head no admite cambio de tenant';
    END IF;
    IF NEW.last_sequence < OLD.last_sequence THEN
        RAISE EXCEPTION 'audit_chain_head no puede rebobinar: % -> %', OLD.last_sequence, NEW.last_sequence;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_audit_chain_head_monotonic
    BEFORE UPDATE OR DELETE ON audit_chain_head
    FOR EACH ROW
    EXECUTE FUNCTION audit_chain_head_monotonic();

CREATE INDEX idx_audit_tenant_resource ON audit_event (tenant_id, resource_type, resource_id, sequence DESC);

CREATE OR REPLACE FUNCTION tenants_with_audit_events()
RETURNS TABLE (tenant_id uuid)
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT DISTINCT a.tenant_id FROM audit_event a WHERE a.tenant_id IS NOT NULL ORDER BY 1
$$;
