-- An unfinished farmer registration, held as the form's own JSON rather than as half-filled rows in
-- users/farmer_profiles/farms. Those tables have NOT NULLs and per-tenant unique indexes on email
-- and phone: a draft living there would have to defeat both, and would block the real registration
-- of an address someone merely typed. Every read over those tables would also need
-- `WHERE status <> 'DRAFT'` added, for ever, and one miss puts a phantom farmer in a dashboard
-- count or the prediction queue.
--
-- The payload is opaque on purpose. Nothing but the client that wrote it ever interprets it, so it
-- is not modelled, not validated and not queried — the form can change shape without a migration.
CREATE TABLE IF NOT EXISTS registration_drafts (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL,
    created_by   UUID        NOT NULL,
    payload      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    -- INT rather than SMALLINT. Postgres hands a smallint back as a Short, and this codebase matches
    -- that exactly where it uses one (NotificationOutboxEntity.attempts) — which would put a Short in
    -- the entity, the port, the service, the DTO and the controller to save two bytes on a table
    -- holding a few hundred rows.
    current_step INT         NOT NULL DEFAULT 0,
    -- Compare-and-set target. Two tabs on one draft is a real case (open the form, open the farmer
    -- list in another tab, come back), and last-write-wins without detection loses the work this
    -- feature exists to keep.
    version      INT         NOT NULL DEFAULT 1,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL
);

-- The list query: this user's drafts in this tenant, newest first.
CREATE INDEX IF NOT EXISTS idx_registration_drafts_owner
    ON registration_drafts (tenant_id, created_by, updated_at DESC);

-- The nightly purge.
CREATE INDEX IF NOT EXISTS idx_registration_drafts_expiry
    ON registration_drafts (expires_at);

-- Same shape as every policy in V36. The platform-scope branch has exactly one caller: the purge,
-- whose whole job is to scan every tenant.
ALTER TABLE registration_drafts ENABLE ROW LEVEL SECURITY;
ALTER TABLE registration_drafts FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS registration_drafts_tenant_isolation ON registration_drafts;
CREATE POLICY registration_drafts_tenant_isolation ON registration_drafts
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- Granted explicitly, even though V31's ALTER DEFAULT PRIVILEGES already covers tables the migration
-- role creates — which is why V38 and V39 carry no grant of their own.
--
-- Default privileges attach to objects created AFTER the statement that declared them, by the role
-- that declared them. That holds in production, where V31 genuinely ran. It does not hold anywhere
-- the schema arrived as a dump with V31 already recorded in flyway_schema_history: the grants were
-- captured, the default-privilege declaration was not, and the next new table is unreachable to
-- agri_app. RegistrationDraftSchemaTest's scratch database is exactly that, and it caught this —
-- the isolation test failed with "permission denied for table registration_drafts".
--
-- One idempotent statement, and this migration no longer depends on a side effect fourteen
-- migrations back still being in force.
GRANT SELECT, INSERT, UPDATE, DELETE ON registration_drafts TO agri_app;

-- "This file is spoken for until X." Photos are uploaded on select and swept 24h later if no entity
-- adopted them (MediaCleanupJob) — which would delete the photos of a 30-day draft while the draft
-- still points at them. An instant rather than a flag: it lapses on its own, so nothing has to
-- remember to clear it when a draft is submitted, deleted or expires.
ALTER TABLE uploaded_media ADD COLUMN IF NOT EXISTS retain_until TIMESTAMP NULL;
