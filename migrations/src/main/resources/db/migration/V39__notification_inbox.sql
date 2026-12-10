-- The in-app inbox. docs/NOTIFICATIONS_PLAN.md built delivery (notification_outbox: email and
-- SMS, with retry and backoff) and listed in-app history as an explicit non-goal. This is that
-- deferred half, and it is a different table for a different reason: the outbox records an
-- attempt to hand a message to an external provider, this records that a person was told
-- something. A SENT outbox row is purged after seven days; a read notification is history.
--
-- One row per RECIPIENT, not per notification. The audience is resolved once, at dispatch. The
-- alternative — one row plus a reads join table — makes a user's history change underneath them
-- when their roles change: promote someone to ADMIN and they retroactively see last month's
-- admin notifications; demote them and their history silently disappears.

CREATE TABLE IF NOT EXISTS notifications (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    -- NOT NULL, unlike notification_outbox.user_id: this table is the fanned-out result, never
    -- the broadcast that produced it.
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_type  TEXT        NOT NULL,
    -- Drives the bell menu's icon and colour. A column rather than something the client derives
    -- from event_type, so adding an event does not need a frontend release to render it.
    severity    TEXT        NOT NULL DEFAULT 'info',
    title       TEXT        NOT NULL,
    body        TEXT        NOT NULL,
    -- Where clicking it goes, e.g. /dashboard/farmers?id=... Null when there is nowhere useful.
    link        TEXT,
    payload     JSONB,
    read_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Unique per USER, not globally: one logical event fans out to many recipients, so a global
    -- key would let the first insert swallow the other forty-nine. Per-user makes a redispatch
    -- idempotent without making a broadcast lossy.
    dedupe_key  TEXT        NOT NULL,

    CONSTRAINT uq_notifications_dedupe UNIQUE (user_id, dedupe_key),
    CONSTRAINT notifications_severity_check
        CHECK (severity IN ('info', 'success', 'warning', 'critical'))
);

-- The list.
CREATE INDEX IF NOT EXISTS idx_notifications_user_recent
    ON notifications (user_id, created_at DESC);

-- The badge. Partial, so read rows — the overwhelming majority over time — are not in it at all.
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
    ON notifications (user_id, created_at DESC)
    WHERE read_at IS NULL;

-- Retention sweeps by age across every tenant.
CREATE INDEX IF NOT EXISTS idx_notifications_created_at
    ON notifications (created_at);

-- Row-level security, using the helpers V36 introduced rather than V32's inline expression.
-- V32 was the first table under RLS and predates them; every table since uses app_current_tenant()
-- and app_platform_scope().
--
-- The platform-scope arm is NOT optional here. NotificationRetentionJob sweeps by age across every
-- tenant, exactly like the outbox sweeper, and runs under TenantContext.withPlatformScope. Without
-- `OR app_platform_scope()` that sweep matches no rows and the purge silently does nothing
-- forever — a failure that looks identical to "there was nothing to purge".
ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS notifications_tenant_isolation ON notifications;

CREATE POLICY notifications_tenant_isolation ON notifications
    USING      (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());
