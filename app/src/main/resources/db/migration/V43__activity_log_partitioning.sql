-- Converts user_activity_logs to a monthly RANGE partition on created_at.
--
-- Same decision as worker_locations (V25) and for the same reason: V42's enrichment columns make
-- every row bigger, and view-logging is about to multiply how many there are, on a VM with ~12 GB
-- disk free shared with Postgres, uploads and images. Retention is 90 days. DROP PARTITION returns
-- the disk instantly; a DELETE over millions of rows holds locks and leaves bloat this machine has
-- no headroom to VACUUM FULL.
--
-- Postgres cannot partition a populated table in place, so this builds the partitioned table
-- alongside the original, copies every row across, drops the original, and renames the new one into
-- place. All of it runs inside the single transaction Flyway already wraps this migration in, so a
-- failure partway through leaves the original table exactly as it was.

CREATE TABLE user_activity_logs_partitioned (
    id           uuid          NOT NULL DEFAULT gen_random_uuid(),
    user_id      uuid,
    tenant_id    uuid,
    action       varchar(100)  NOT NULL,
    resource     varchar(100)  NOT NULL,
    feature_key  varchar(100),
    resource_id  varchar(255),
    details      jsonb,
    status       varchar(20)   NOT NULL DEFAULT 'SUCCESS',
    ip_address   varchar(45),
    user_agent   varchar(500),
    created_at   timestamptz   NOT NULL DEFAULT now(),
    -- V42 enrichment columns, carried across unchanged.
    action_type   varchar(40),
    entity_type   varchar(60),
    entity_label  varchar(200),
    changes       jsonb,
    geo_country   varchar(80),
    geo_region    varchar(120),
    geo_city      varchar(120),
    device_type   varchar(20),
    os_name       varchar(60),
    browser_name  varchar(60),
    -- Named distinctly for now: the original table (and its same-named pkey index) is still around
    -- until the DROP below. Renamed back to user_activity_logs_pkey once that's gone.
    CONSTRAINT user_activity_logs_partitioned_pkey PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

-- Monthly partitions from the oldest existing row through three months ahead, so both today's
-- inserts and the near future have somewhere to land — an INSERT with no matching partition is an
-- ERROR, not a silent drop. On an empty table (e.g. this test fixture) there is no oldest row, so
-- the range starts at the current month instead.
DO $$
DECLARE
    start_month  date;
    end_month    date;
    cursor_month date;
    part_name    text;
BEGIN
    SELECT date_trunc('month', coalesce(min(created_at), now()))::date
      INTO start_month
      FROM user_activity_logs;

    end_month := (date_trunc('month', now()) + interval '3 months')::date;
    cursor_month := start_month;

    WHILE cursor_month <= end_month LOOP
        part_name := 'user_activity_logs_' || to_char(cursor_month, 'YYYY_MM');
        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS %I PARTITION OF user_activity_logs_partitioned FOR VALUES FROM (%L) TO (%L)',
            part_name, cursor_month, (cursor_month + interval '1 month')::date
        );
        cursor_month := (cursor_month + interval '1 month')::date;
    END LOOP;
END
$$;

INSERT INTO user_activity_logs_partitioned (
    id, user_id, tenant_id, action, resource, feature_key, resource_id, details, status,
    ip_address, user_agent, created_at,
    action_type, entity_type, entity_label, changes, geo_country, geo_region, geo_city,
    device_type, os_name, browser_name
)
SELECT
    id, user_id, tenant_id, action, resource, feature_key, resource_id, details, status,
    ip_address, user_agent, created_at,
    action_type, entity_type, entity_label, changes, geo_country, geo_region, geo_city,
    device_type, os_name, browser_name
FROM user_activity_logs;

-- Takes the FKs, the RLS policy and the old pkey index with it — all recreated below against the
-- new table.
DROP TABLE user_activity_logs;

ALTER TABLE user_activity_logs_partitioned RENAME TO user_activity_logs;
ALTER TABLE user_activity_logs RENAME CONSTRAINT user_activity_logs_partitioned_pkey TO user_activity_logs_pkey;

ALTER TABLE user_activity_logs
    ADD CONSTRAINT user_activity_logs_tenant_id_tenants_id_fk
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE CASCADE;
ALTER TABLE user_activity_logs
    ADD CONSTRAINT user_activity_logs_user_id_users_id_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL;

-- The table had no indexes beyond its primary key, so the activity feed was a sequential scan.
-- Created on the parent: Postgres creates a matching index on every existing partition and on every
-- partition added later.
CREATE INDEX idx_user_activity_logs_tenant_created ON user_activity_logs (tenant_id, created_at DESC);
CREATE INDEX idx_user_activity_logs_user_created ON user_activity_logs (user_id, created_at DESC);

ALTER TABLE user_activity_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_activity_logs FORCE ROW LEVEL SECURITY;
CREATE POLICY user_activity_logs_tenant_isolation ON user_activity_logs
    USING      (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- Belt and suspenders, matching worker_locations (V36): the policy on the parent covers every
-- partition reached through it, but a query naming a partition directly would bypass it, so each
-- partition is put under its own row security too.
DO $$
DECLARE part text;
BEGIN
    FOR part IN
        SELECT c.relname FROM pg_class c
          JOIN pg_inherits i ON i.inhrelid = c.oid
          JOIN pg_class p ON p.oid = i.inhparent
         WHERE p.relname = 'user_activity_logs'
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', part);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', part);
    END LOOP;
END
$$;

-- Same reason as worker_locations (V35): the next task's retention sweep runs as agri_app and
-- creates/drops monthly partitions from the running application, and attaching a partition requires
-- owning the parent. Without this, the three partitions created above keep working, and roughly
-- three months from now every audit write starts failing with "no partition of relation found"
-- because agri_app cannot create the next one.
--
-- Guarded rather than unconditional like V35's: this migration also runs against a schema-only copy
-- of production (MigrationTestSupport's baseline fixture, captured with --no-owner --no-privileges,
-- deliberately excluding role objects) where V31/V35 are already marked applied and so never
-- actually recreate agri_app. Unconditional ALTER TABLE ... OWNER TO agri_app fails there with
-- "role \"agri_app\" does not exist" — verified directly. In every real deployment agri_app already
-- exists (V31 ran first), so the branch always taken there is the same ALTER as V35's.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'agri_app') THEN
        ALTER TABLE user_activity_logs OWNER TO agri_app;

        DECLARE part text;
        BEGIN
            FOR part IN
                SELECT c.relname
                  FROM pg_class c
                  JOIN pg_inherits i ON i.inhrelid = c.oid
                  JOIN pg_class p ON p.oid = i.inhparent
                 WHERE p.relname = 'user_activity_logs'
            LOOP
                EXECUTE format('ALTER TABLE %I OWNER TO agri_app', part);
            END LOOP;
        END;
    END IF;
END
$$;

COMMENT ON TABLE user_activity_logs IS
    'Audit log of user actions. Partitioned monthly on created_at. Retention: 90 days, enforced by dropping whole partitions.';

COMMENT ON COLUMN user_activity_logs.tenant_id IS
    'AuditLogServiceImpl (V37) refuses to write a row with an unresolvable tenant. No row has a null tenant_id today; this migration does not change that.';
