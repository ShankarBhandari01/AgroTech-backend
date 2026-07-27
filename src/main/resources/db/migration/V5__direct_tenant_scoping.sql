-- Denormalizes tenant_id directly onto tables that were only tenant-scoped transitively (via a
-- join through users.tenant_id): farmer_profiles, extension_worker_profiles,
-- office_user_profiles. farmer_predictions already had a nullable, unenforced tenant_id column —
-- this backfills its one legacy gap and promotes it to NOT NULL + FK + indexed.
--
-- Rationale: matches the pattern used by Shopify (shop_id on every table), Salesforce (org_id),
-- and other multi-tenant platforms — every table that is ever queried directly should carry its
-- own tenant_id, even when derivable via a join. This lets every hot-path query use a clean
-- composite (tenant_id, ...) index, enables Postgres Row-Level Security per-table as a
-- defense-in-depth backstop independent of application code remembering the join, and removes an
-- entire class of "forgot the join" cross-tenant bugs.

ALTER TABLE farmer_profiles ADD COLUMN IF NOT EXISTS tenant_id UUID;
UPDATE farmer_profiles fp SET tenant_id = u.tenant_id FROM users u WHERE u.id = fp.user_id AND fp.tenant_id IS NULL;
ALTER TABLE farmer_profiles ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE farmer_profiles ADD CONSTRAINT fk_farmer_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
CREATE INDEX IF NOT EXISTS idx_farmer_profiles_tenant ON farmer_profiles (tenant_id);
CREATE INDEX IF NOT EXISTS idx_farmer_profiles_tenant_vulnerability ON farmer_profiles (tenant_id, vulnerability_score DESC);

ALTER TABLE extension_worker_profiles ADD COLUMN IF NOT EXISTS tenant_id UUID;
UPDATE extension_worker_profiles e SET tenant_id = u.tenant_id FROM users u WHERE u.id = e.user_id AND e.tenant_id IS NULL;
ALTER TABLE extension_worker_profiles ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE extension_worker_profiles ADD CONSTRAINT fk_extension_worker_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
CREATE INDEX IF NOT EXISTS idx_extension_worker_profiles_tenant ON extension_worker_profiles (tenant_id);

ALTER TABLE office_user_profiles ADD COLUMN IF NOT EXISTS tenant_id UUID;
UPDATE office_user_profiles o SET tenant_id = u.tenant_id FROM users u WHERE u.id = o.user_id AND o.tenant_id IS NULL;
ALTER TABLE office_user_profiles ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE office_user_profiles ADD CONSTRAINT fk_office_user_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
CREATE INDEX IF NOT EXISTS idx_office_user_profiles_tenant ON office_user_profiles (tenant_id);

UPDATE farmer_predictions fpr
SET tenant_id = u.tenant_id
FROM farmer_profiles fp
JOIN users u ON u.id = fp.user_id
WHERE fp.user_id = fpr.farmer_id AND fpr.tenant_id IS NULL;

ALTER TABLE farmer_predictions ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE farmer_predictions ADD CONSTRAINT fk_farmer_predictions_tenant FOREIGN KEY (tenant_id) REFERENCES tenants(id);
CREATE INDEX IF NOT EXISTS idx_farmer_predictions_tenant ON farmer_predictions (tenant_id);
