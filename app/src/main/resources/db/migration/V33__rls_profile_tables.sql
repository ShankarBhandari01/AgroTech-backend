-- Row-level security for the profile tables, following interventions (V32).
--
-- Three of the four, not four. `farmer_profiles` is deliberately left out — see the end of this
-- file, because the reason is the general rule for everything still on the list.
--
-- These three qualify on the same three tests V32 used:
--   * no NULL tenant_id (a NULL row is invisible to everyone once RLS is on: NULL = x is NULL)
--   * tenant_id is NOT NULL with no default, and every insert path sets it explicitly, so
--     WITH CHECK has something to check
--   * reached only from authenticated requests — RegisterUserUseCase, UsersService,
--     FarmerServiceImpl, ExtensionWorkerService and the admin dashboard use cases, all of which
--     run inside a request that carries a tenant

ALTER TABLE farms ENABLE ROW LEVEL SECURITY;
ALTER TABLE farms FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS farms_tenant_isolation ON farms;
CREATE POLICY farms_tenant_isolation ON farms
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE extension_worker_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE extension_worker_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS extension_worker_profiles_tenant_isolation ON extension_worker_profiles;
CREATE POLICY extension_worker_profiles_tenant_isolation ON extension_worker_profiles
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE office_user_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE office_user_profiles FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS office_user_profiles_tenant_isolation ON office_user_profiles;
CREATE POLICY office_user_profiles_tenant_isolation ON office_user_profiles
    USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid);

-- Why farmer_profiles is NOT here
--
-- PredictionEventListener writes to it — farmerRepository.update(farmer.copy(vulnerabilityScore =
-- ...)) — and it is driven by PredictionQueueConsumer, which runs on CoroutineScope(Dispatchers.IO)
-- launched from ApplicationReadyEvent. That has no request and therefore no tenant, so under a
-- policy its read returns nothing, its update matches no row, and farmer vulnerability scores stop
-- being written. Nothing fails; the numbers just stop moving.
--
-- That is the shape of every remaining table on the list. RLS is safe for a table exactly when the
-- code touching it always knows which tenant it is acting for, and the background paths currently
-- do not. They need a tenant established per unit of work — each queue message already carries one
-- — before their tables can be covered. Enabling the policy first would trade a visible security
-- gap for an invisible data one.
