-- farmer_profiles and farmer_predictions, which V33 deliberately left open.
--
-- V33 excluded farmer_profiles because PredictionEventListener writes it from a queue consumer
-- running on CoroutineScope(Dispatchers.IO) — no request, no tenant, so a policy would have made
-- its update match no row and vulnerability scores would have stopped moving with no error
-- anywhere. farmer_predictions is written from the same three handlers.
--
-- Those handlers now declare their tenant. Every prediction event already carries the tenantId it
-- belongs to, and each handler runs its body inside TenantContext.withTenant(event.tenantId), which
-- puts the value where TenantScopedConnectionFactory reads it.
--
-- That the declaration survives the hop into Spring Data R2DBC was measured, not assumed: a probe
-- issuing `SELECT current_setting('app.tenant_id', true)` through DatabaseClient from inside a
-- withTenant block, in a detached coroutine with no request, read back the declared value, and read
-- back empty outside the block.
--
-- Both tables pass the rest of the checklist: no NULL tenant_id, NOT NULL with no default, and set
-- explicitly on every insert path.

ALTER TABLE farmer_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE farmer_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS farmer_profiles_tenant_isolation ON farmer_profiles;
CREATE POLICY farmer_profiles_tenant_isolation ON farmer_profiles
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE farmer_predictions ENABLE ROW LEVEL SECURITY;
ALTER TABLE farmer_predictions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS farmer_predictions_tenant_isolation ON farmer_predictions;
CREATE POLICY farmer_predictions_tenant_isolation ON farmer_predictions
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

-- Still uncovered, and not for the same reason: notification_outbox, uploaded_media, worker_shifts
-- and worker_locations belong to sweepers — the outbox sweeper, media cleanup, shift retention —
-- which scan ACROSS tenants by design. Declaring a tenant for them would be a lie; they need either
-- a per-tenant loop or an explicitly privileged path, which is a design decision rather than a
-- migration. The login and activation tables (users, roles, tenant_settings, user_sessions,
-- user_invite_tokens) are a third case again: they are read before a tenant is known.
