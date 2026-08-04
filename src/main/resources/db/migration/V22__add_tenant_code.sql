-- Short, globally-unique, immutable tenant code (e.g. "FX"). Leads the user reference number
-- format CODE-PREFIX-SEQ (see V23) so it must contain no hyphens. Backfilled from the slug:
-- uppercase, alphanumerics only, first 4 chars; collisions get the smallest numeric suffix.
-- Mirrors TenantCode.defaultFromSlug so runtime-created and backfilled codes agree.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS code VARCHAR(6);

WITH base AS (
    SELECT id,
           left(upper(regexp_replace(slug, '[^a-zA-Z0-9]', '', 'g')), 4) AS raw
    FROM tenants
    WHERE code IS NULL
),
deduped AS (
    SELECT id, raw,
           row_number() OVER (PARTITION BY raw ORDER BY id) AS rn
    FROM base
)
UPDATE tenants t
SET code = CASE WHEN d.rn = 1 THEN d.raw ELSE d.raw || (d.rn - 1)::text END
FROM deduped d
WHERE t.id = d.id;

ALTER TABLE tenants ALTER COLUMN code SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tenants_code ON tenants (code);
