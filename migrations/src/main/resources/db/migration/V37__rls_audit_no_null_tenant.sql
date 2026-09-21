-- Removes the `tenant_id IS NULL` branch V36 put on user_activity_logs.
--
-- That branch existed because AuditLogServiceImpl stored whatever tenantResolver.resolve returned,
-- null included, so an insert with an unresolvable tenant produced a row belonging to nobody — and
-- refusing those inserts would have lost audit events. It now refuses to write such a row at all,
-- and runs each write as the tenant it is writing, so the branch has nothing left to permit.
--
-- The 15 existing null-tenant rows are NOT deleted. They are audit records, and the fact that they
-- cannot be attributed is itself worth keeping. They stay reachable through the platform-scope
-- branch below, which is how an operator would go and look at them; no tenant can see them, which
-- is correct, because no tenant can be shown to own them.
--
-- All 15 are auth/login and auth/register from 2026-07-25/26, written by AuditLogWebFilter before
-- auth/login moved to AuthService — which records the tenant it resolved from the header. There is
-- no information anywhere from which to recover their tenant, so backfilling would mean inventing
-- attribution for security events, which is worse than admitting the gap.

ALTER TABLE user_activity_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_activity_logs FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_activity_logs_tenant_isolation ON user_activity_logs;
CREATE POLICY user_activity_logs_tenant_isolation ON user_activity_logs
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- Nothing may create another one. A NOT NULL constraint is the wrong tool — it would reject the
-- insert at the database rather than at the caller, and the existing rows would have to be deleted
-- or rewritten to add it. This records the intent where the next person will look.
COMMENT ON COLUMN user_activity_logs.tenant_id IS
    'Never null for rows written after V37: AuditLogServiceImpl refuses an unresolvable tenant. '
    'The 15 null rows predate that and are reachable only under platform scope.';
