-- Backfill tenant_id on legacy intervention rows.
--
-- The admin dashboard's intervention log is tenant-scoped (AdminDashboardInterventionsUseCase ->
-- InterventionRepository.findAllForTenant filters on interventions.tenant_id). A batch of early
-- demo/seed interventions was inserted with a NULL tenant_id, so they matched no tenant and the
-- "Current Interventions" / intervention-log widgets rendered empty even though rows existed.
--
-- createIntervention() already sets tenant_id for every new intervention, so this is a one-time
-- repair of pre-existing rows and a no-op on environments that never had orphaned data. Each
-- intervention is attributed to the tenant of its assigned extension worker — the only reliable
-- tenant signal on the row (region_id is a global, tenant-agnostic reference).
UPDATE interventions i
SET tenant_id = u.tenant_id,
    updated_at = NOW()
FROM users u
WHERE i.extension_worker_id = u.id
  AND i.tenant_id IS NULL
  AND u.tenant_id IS NOT NULL;
