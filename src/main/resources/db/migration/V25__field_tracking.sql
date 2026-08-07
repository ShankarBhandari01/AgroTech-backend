-- Field tracking for extension workers (Phase 1).
--
-- Consent model: a location fix is only accepted inside an OPEN shift. The worker starts and stops
-- the shift, which makes the off-switch theirs rather than an admin's. Nothing here is written
-- outside that window, so "were they tracked off duty" is answerable by construction, not by policy.

CREATE TABLE IF NOT EXISTS worker_shifts (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    ended_at     TIMESTAMPTZ,
    point_count  INTEGER     NOT NULL DEFAULT 0,
    distance_m   INTEGER     NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- One open shift per user. A partial unique index rather than application logic: a flaky client
-- retrying "start shift" would otherwise open several, and every later query would have to guess
-- which one is real.
CREATE UNIQUE INDEX IF NOT EXISTS uq_worker_shifts_open
    ON worker_shifts (user_id) WHERE ended_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_worker_shifts_tenant_started
    ON worker_shifts (tenant_id, started_at DESC);

-- Partitioned by recorded_at so 90-day retention is DROP PARTITION (instant) rather than a DELETE
-- over millions of rows that would bloat the table and hold locks on a single shared VM.
CREATE TABLE IF NOT EXISTS worker_locations (
    tenant_id    UUID             NOT NULL,
    user_id      UUID             NOT NULL,
    shift_id     UUID             NOT NULL,
    latitude     DOUBLE PRECISION NOT NULL,
    longitude    DOUBLE PRECISION NOT NULL,
    accuracy_m   REAL,
    speed_mps    REAL,
    heading_deg  REAL,
    battery_pct  SMALLINT,
    -- Device clock. Deliberately separate from received_at: a phone syncing a buffered queue after
    -- hours without signal must land its points at the time they were TAKEN, not the time they
    -- arrived, or every offline stretch reads as the worker teleporting.
    recorded_at  TIMESTAMPTZ      NOT NULL,
    received_at  TIMESTAMPTZ      NOT NULL DEFAULT now(),

    -- Makes replaying a batch idempotent: a client that uploads, loses the ack and retries writes
    -- nothing the second time. Must include the partition key to be enforceable.
    CONSTRAINT uq_worker_locations_user_time UNIQUE (user_id, recorded_at)
) PARTITION BY RANGE (recorded_at);

CREATE INDEX IF NOT EXISTS idx_worker_locations_tenant_user_time
    ON worker_locations (tenant_id, user_id, recorded_at DESC);

CREATE INDEX IF NOT EXISTS idx_worker_locations_shift
    ON worker_locations (shift_id, recorded_at);

-- Monthly partitions. Created ahead of time by FieldRetentionJob; these first few exist so the
-- table is usable the moment the migration lands, including on a fresh database where the
-- scheduler has not run yet. A missing partition is an INSERT error, not a silent drop.
CREATE TABLE IF NOT EXISTS worker_locations_2026_08 PARTITION OF worker_locations
    FOR VALUES FROM ('2026-08-01') TO ('2026-09-01');
CREATE TABLE IF NOT EXISTS worker_locations_2026_09 PARTITION OF worker_locations
    FOR VALUES FROM ('2026-09-01') TO ('2026-10-01');
CREATE TABLE IF NOT EXISTS worker_locations_2026_10 PARTITION OF worker_locations
    FOR VALUES FROM ('2026-10-01') TO ('2026-11-01');

COMMENT ON TABLE worker_locations IS
    'Raw GPS fixes from extension workers on shift. Retention: 90 days, enforced by dropping whole partitions (FieldRetentionJob).';

-- The permission Authz.FIELD_TRACKING_READ requires. Without this row the check can never pass,
-- because check(auth, roles, perms) is role AND permission — the endpoint would 403 for everyone
-- including SUPER_ADMIN, which is exactly the failure mode that made the Online tab unusable.
INSERT INTO permissions (name, description)
VALUES ('field:track', 'View extension-worker live positions and location history')
ON CONFLICT (name) DO NOTHING;

-- Granted to the administrative roles only, and per tenant, since roles are tenant-scoped.
-- Deliberately NOT granted to EXTENSION_WORKER: a worker reads their own trail through
-- /field/me/trail, which requires no permission at all. Seeing where OTHER staff have been is a
-- separate, supervisory act.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM roles r
  CROSS JOIN permissions p
 WHERE p.name = 'field:track'
   AND r.name IN ('ADMIN', 'SUPER_ADMIN', 'OWNER')
ON CONFLICT (role_id, permission_id) DO NOTHING;
