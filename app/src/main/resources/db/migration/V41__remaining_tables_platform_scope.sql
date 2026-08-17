-- Bring the last five tables onto the policy shape everything else already uses.
--
-- V32, V33 and V34 were written before V36 introduced app_current_tenant() and
-- app_platform_scope(), so they inlined the tenant match and had no platform arm. V36 moved every
-- table it touched onto the helpers; the tables it did not touch were simply left behind. The
-- split is an accident of ordering, not a decision that these five should be invisible to
-- platform-scoped work.
--
-- V40 fixed farmer_predictions because it had grown a sweeper and the omission had teeth: a
-- cross-tenant reaper matched ZERO rows and reported nothing, for ever, indistinguishably from
-- having nothing to do. These five have no sweeper today. They are changed now so that the next
-- one does not have to rediscover the same silent failure — the symptom is a job that runs
-- cleanly, logs nothing, and reports zero every single time.
--
-- This does not widen ordinary request access by one row. `app.platform_scope` is set only by
-- TenantContext.withPlatformScope, which exists in a small number of deliberately greppable
-- places, and the tenant arm is unchanged. What it changes is that deliberate cross-tenant work
-- can now see these tables at all.

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'extension_worker_profiles',
        'farmer_profiles',
        'farms',
        'interventions',
        'office_user_profiles'
    ] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        -- FORCE so the table's owner is subject to its own policy. Without it "the app happens to
        -- own the table" becomes the security model, which is not one.
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('DROP POLICY IF EXISTS %I ON %I', t || '_tenant_isolation', t);
        EXECUTE format(
            'CREATE POLICY %I ON %I USING (tenant_id = app_current_tenant() OR app_platform_scope())'
            || ' WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope())',
            t || '_tenant_isolation', t
        );
    END LOOP;
END
$$;

-- After this, every RLS-protected table in the schema is on the same shape. A query for the ones
-- that are not should return nothing:
--
--   SELECT c.relname FROM pg_policy p JOIN pg_class c ON c.oid = p.polrelid
--    WHERE pg_get_expr(p.polqual, p.polrelid) NOT LIKE '%platform_scope%';
