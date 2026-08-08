-- Universal notification delivery. See docs/NOTIFICATIONS_PLAN.md for the full argument.
--
-- Two tables, one concern: get a credential to a new staff member without an admin reading it out
-- over the phone.
--
-- notification_outbox exists because the notification and the row it is about must be created
-- atomically. A Redis queue cannot join that transaction, and production Redis runs RDB-only with
-- no AOF, so an enqueue can be lost by up to 60 seconds on a crash. Postgres is already in the
-- transaction; using it costs one table and one scheduled sweeper. There is deliberately NO queue:
-- the sweeper is the consumer.

CREATE TABLE IF NOT EXISTS notification_outbox (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    -- Nullable: a WEBSOCKET fan-out targets roles within a tenant, not one person.
    user_id             UUID        REFERENCES users (id) ON DELETE CASCADE,
    event_type          TEXT        NOT NULL,   -- UserInvited, PasswordResetRequested, ...
    channel             TEXT        NOT NULL,   -- EMAIL | SMS | WEBSOCKET

    -- Rendered once at dispatch, NOT at send time. Re-rendering on retry could mint a different
    -- activation link from the one an earlier attempt may already have delivered.
    destination         TEXT,                   -- email address or E.164 phone; NULL for websocket
    subject             TEXT,
    body                TEXT        NOT NULL,
    payload             JSONB,                  -- websocket `result` map

    status              TEXT        NOT NULL DEFAULT 'PENDING',  -- PENDING|SENDING|SENT|FAILED
    attempts            SMALLINT    NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_error          TEXT,
    provider_message_id TEXT,

    -- One logical notification per channel, one row. Makes a double-submitted "create user"
    -- idempotent in the database rather than in a check-then-act race in application code.
    dedupe_key          TEXT        NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_notification_outbox_dedupe UNIQUE (dedupe_key, channel)
);

-- The sweeper's only query: due work, oldest first. Partial, so SENT rows — the overwhelming
-- majority within minutes — are not in the index at all.
CREATE INDEX IF NOT EXISTS idx_notification_outbox_due
    ON notification_outbox (next_attempt_at)
    WHERE status IN ('PENDING', 'SENDING');

-- Backs the admin's "what failed?" view.
CREATE INDEX IF NOT EXISTS idx_notification_outbox_tenant_status
    ON notification_outbox (tenant_id, status, created_at DESC);


-- Single-use, time-limited activation / reset tokens.
--
-- This exists so that a generated password is never the thing delivered. A password mailed to
-- someone persists in the provider's message log, in their mailbox, and in every device that syncs
-- it, with no way to recall it — and today the admin who generates it knows it, which makes every
-- audit row for that user repudiable.
CREATE TABLE IF NOT EXISTS user_invite_tokens (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- SHA-256 of the raw token, never the token itself: a database dump must not be a set of live
    -- credentials. Unique because lookup is BY hash — the raw value is never a search term.
    token_hash   TEXT        NOT NULL UNIQUE,
    purpose      TEXT        NOT NULL,   -- ACTIVATION | PASSWORD_RESET
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ,
    created_by   UUID        REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "Is there a live token for this user?" — drives the admin's Resend button, and lets a newly
-- minted token invalidate its predecessors.
CREATE INDEX IF NOT EXISTS idx_user_invite_tokens_user
    ON user_invite_tokens (user_id, purpose) WHERE used_at IS NULL;
