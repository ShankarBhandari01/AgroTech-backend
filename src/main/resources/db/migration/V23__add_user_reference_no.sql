-- Memorable per-user reference number "<tenants.code>-<FRM|STF>-<seq>" (e.g. FX-FRM-000123).
-- FRM = farmers, STF = staff (any operator role); guests get none. The numeric part is a
-- per-(tenant, population) sequence held in reference_counters. Backfills existing users in
-- signup order; only fills NULLs, so it is safe to re-run.
ALTER TABLE users ADD COLUMN IF NOT EXISTS reference_no TEXT;

CREATE TABLE IF NOT EXISTS reference_counters (
    tenant_id  UUID        NOT NULL,
    population VARCHAR(16) NOT NULL,   -- 'FARMER' | 'STAFF'
    last_seq   BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, population)
);

WITH classified AS (
    SELECT u.id, u.tenant_id, u.created_at,
        CASE
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name = 'FARMER') THEN 'FARMER'
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name IN
                       ('OFFICE_USER','EXTENSION_WORKER','ADMIN','SUPER_ADMIN','OWNER')) THEN 'STAFF'
          ELSE NULL
        END AS population
    FROM users u
    WHERE u.reference_no IS NULL
),
numbered AS (
    SELECT id, tenant_id, population,
        ROW_NUMBER() OVER (PARTITION BY tenant_id, population
                           ORDER BY created_at, id) AS seq
    FROM classified WHERE population IS NOT NULL
)
UPDATE users u
SET reference_no = t.code || '-'
                   || CASE n.population WHEN 'FARMER' THEN 'FRM' ELSE 'STF' END
                   || '-' || lpad(n.seq::text, 6, '0')
FROM numbered n JOIN tenants t ON t.id = n.tenant_id
WHERE u.id = n.id;

-- Seed counters. Code has no '-', so population+seq are the fixed 2nd/3rd '-' segments.
INSERT INTO reference_counters (tenant_id, population, last_seq)
SELECT tenant_id,
       CASE split_part(reference_no, '-', 2) WHEN 'FRM' THEN 'FARMER' ELSE 'STAFF' END,
       MAX(split_part(reference_no, '-', 3)::bigint)
FROM users WHERE reference_no IS NOT NULL
GROUP BY tenant_id, 2
ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = EXCLUDED.last_seq;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_tenant_reference_no
    ON users (tenant_id, reference_no) WHERE reference_no IS NOT NULL;
