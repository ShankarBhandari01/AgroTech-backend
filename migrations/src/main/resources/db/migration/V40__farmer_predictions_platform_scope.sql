-- Let a cross-tenant sweep see farmer_predictions.
--
-- A prediction row is written `queued` before its job goes to Redis and moved to `running` while
-- the model works. If the job is lost — Redis is RDB-only, so a crash drops up to a minute of
-- writes — or the consumer dies mid-run, the row stays non-terminal and nothing ever reconciles
-- it. Six such rows exist in the dev database right now, the oldest 22 days old, each one a
-- permanent spinner for whoever asked for it.
--
-- The reaper that fixes that has to read across every tenant: it cannot know which tenants have
-- stranded rows without looking first. That is the case TenantContext.withPlatformScope exists
-- for. But this table's policy predates V36 — it still carries V32's shape, matching on the
-- tenant alone with no platform arm — so a platform-scoped sweep would match ZERO rows and purge
-- nothing, forever, indistinguishably from having nothing to do.
--
-- Adding the arm does not widen ordinary request access by one row. `app.platform_scope` is set
-- only by withPlatformScope, which exists in a handful of deliberately greppable places.

ALTER TABLE farmer_predictions ENABLE ROW LEVEL SECURITY;
ALTER TABLE farmer_predictions FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS farmer_predictions_tenant_isolation ON farmer_predictions;

CREATE POLICY farmer_predictions_tenant_isolation ON farmer_predictions
    USING      (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- KNOWN TRAP, deliberately left for a decision rather than fixed here.
--
-- Five other tables are still on the pre-V36 shape and would behave the same way if anything ever
-- swept them across tenants:
--
--     extension_worker_profiles, farmer_profiles, farms, interventions, office_user_profiles
--
-- The split is an accident of migration order — V32/V33/V34 were written before V36 introduced
-- app_current_tenant()/app_platform_scope() — not a decision that these five should be invisible
-- to platform-scoped work. Only farmer_predictions is changed here because only it has a sweeper.
-- The symptom to recognise if one of the others grows one: the job runs, logs nothing, and
-- reports zero rows every single time.
