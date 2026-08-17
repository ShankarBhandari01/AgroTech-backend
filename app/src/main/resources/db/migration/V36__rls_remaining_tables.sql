-- The rest of the tenant-scoped tables.
--
-- These needed application changes first, not just policies. Three groups, three problems:
--
--   * users, roles, tenant_settings, user_sessions were read by login before any tenant existed.
--     Login resolves the tenant from the X-Tenant header on its first line, so the rest of it now
--     runs inside TenantContext.withTenant. Refresh takes its tenant from the session blob in Redis,
--     which is read before the database. Sign-up declares the tenant it just created.
--   * notification_outbox, uploaded_media, worker_shifts and worker_locations belong to sweepers
--     whose entire purpose is to scan every tenant. They cannot know which tenants have work
--     without reading first, so they run under an explicit platform scope rather than pretending to
--     act for someone.
--   * user_invite_tokens is looked up by token hash, and the tenant is a column on the row being
--     found. That single read is platform-scoped; everything after it runs as the token's tenant.
--
-- Hence the second branch on every policy below. `app.platform_scope` is set only by
-- TenantContext.withPlatformScope, which exists in six places and is meant to stay greppable. It is
-- stamped on every connection acquisition exactly like app.tenant_id, so it can never leak from one
-- pooled borrower to the next.

CREATE OR REPLACE FUNCTION app_current_tenant() RETURNS uuid
    LANGUAGE sql STABLE AS
$$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid $$;

CREATE OR REPLACE FUNCTION app_platform_scope() RETURNS boolean
    LANGUAGE sql STABLE AS
$$ SELECT coalesce(current_setting('app.platform_scope', true), '') = 'on' $$;

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'users', 'roles', 'tenant_settings', 'user_sessions', 'reference_counters', 'alerts',
        'user_invite_tokens', 'notification_outbox', 'uploaded_media', 'worker_shifts'
    ] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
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

-- Partitioned: the policy goes on the parent and covers every partition reached through it, but a
-- query naming a partition directly would bypass it, so each one is enabled in its own right.
ALTER TABLE worker_locations ENABLE ROW LEVEL SECURITY;
ALTER TABLE worker_locations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS worker_locations_tenant_isolation ON worker_locations;
CREATE POLICY worker_locations_tenant_isolation ON worker_locations
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

DO $$
DECLARE part text;
BEGIN
    FOR part IN
        SELECT c.relname FROM pg_class c
          JOIN pg_inherits i ON i.inhrelid = c.oid
          JOIN pg_class p ON p.oid = i.inhparent
         WHERE p.relname = 'worker_locations'
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', part);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', part);
    END LOOP;
END
$$;

-- user_activity_logs takes a third branch: NULL is allowed.
--
-- AuditLogWebFilter reads the tenant off the request's JWT, so an unauthenticated request — a
-- failed login, a health check — is audited with no tenant at all. There are 15 such rows today and
-- more will arrive. Without this branch those inserts would be refused by WITH CHECK and the audit
-- trail would quietly lose exactly the events most worth keeping.
--
-- A NULL-tenant row is visible to everyone, which is acceptable only because it belongs to nobody:
-- it records an action taken before any organisation was identified. Attributing them properly
-- (login already knows the tenant before it writes its attempt) would let this branch go.
ALTER TABLE user_activity_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_activity_logs FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_activity_logs_tenant_isolation ON user_activity_logs;
CREATE POLICY user_activity_logs_tenant_isolation ON user_activity_logs
    USING (tenant_id = app_current_tenant() OR tenant_id IS NULL OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR tenant_id IS NULL OR app_platform_scope());
