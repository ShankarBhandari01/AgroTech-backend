-- First table under row-level security. One table on purpose: the policy shape, the connection
-- plumbing that feeds it and the deployment change it depends on all get proven against something
-- with four rows and a single admin screen before the other twenty tables follow.
--
-- `interventions` was chosen because it is reachable only from authenticated admin-dashboard
-- requests. Anything touched by login, activation or tenant sign-up runs with no tenant at all and
-- would be locked out by a policy; anything touched by a scheduled job has the same problem. It
-- also has no NULL tenant_id, which matters more than it looks: NULL = <anything> is NULL, not
-- true, so a row with a NULL tenant_id becomes invisible to everyone the moment RLS is enabled.
-- (user_activity_logs has 15 such rows today, from failed logins recorded before a tenant is
-- known — it needs those backfilled or a policy that accounts for them before its turn comes.)

ALTER TABLE interventions ENABLE ROW LEVEL SECURITY;

-- Subjects the table's OWNER to its own policies. Not sufficient on its own — a superuser still
-- bypasses everything, which is why V31 exists — but without it a non-superuser owner would be
-- exempt, and "the app happens to own the table" is not a security model.
ALTER TABLE interventions FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS interventions_tenant_isolation ON interventions;

-- `current_setting(..., true)` returns NULL rather than raising when the parameter was never set,
-- which is the case for any connection that did not come through TenantScopedConnectionFactory —
-- Flyway's own, for instance. `nullif(..., '')` handles the other half: that factory writes an
-- empty string for unauthenticated requests and background work, and ''::uuid would raise.
--
-- Both paths therefore end at NULL, and `tenant_id = NULL` is NULL, never true. A connection with
-- no tenant sees no rows and can write none. That is the intended failure direction: a bug here
-- shows up as missing data, not as another organisation's data.
CREATE POLICY interventions_tenant_isolation ON interventions
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);
