-- Registration is trivially duplicable. A double-click, a client retrying a request that actually
-- succeeded, a proxy timing out after the row was written — each creates a second farmer with a
-- second reference number, and the only sign is a duplicate in a list somebody reads later.
--
-- The client sends a key per attempt (`Idempotency-Key`); this table is what makes the second
-- attempt return the first attempt's farmer instead of making another one.
CREATE TABLE IF NOT EXISTS idempotency_keys (
    tenant_id      UUID        NOT NULL,
    -- The endpoint is part of the identity, not decoration: the same client-generated key arriving
    -- at a different operation is a different request, and collapsing them would return a farmer to
    -- a caller who asked for something else entirely.
    endpoint       TEXT        NOT NULL,
    idempotency_key TEXT       NOT NULL,

    created_by     UUID        NOT NULL,
    -- SHA-256 of the request body. Same key, different body is a client bug — a key that was not
    -- rotated between two farmers — and without this it silently returns the first farmer to
    -- somebody who is trying to register the second.
    request_hash   TEXT        NOT NULL,
    -- Null until the registration commits. Null on a replay therefore means "still in flight",
    -- which is a different answer from "here is what it produced".
    result_user_id UUID,

    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at     TIMESTAMPTZ NOT NULL DEFAULT now() + interval '24 hours',

    PRIMARY KEY (tenant_id, endpoint, idempotency_key)
);

-- The nightly purge.
CREATE INDEX IF NOT EXISTS idx_idempotency_keys_expiry
    ON idempotency_keys (expires_at);

-- Same policy shape as V36. No platform-scope caller other than the purge.
ALTER TABLE idempotency_keys ENABLE ROW LEVEL SECURITY;
ALTER TABLE idempotency_keys FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS idempotency_keys_tenant_isolation ON idempotency_keys;
CREATE POLICY idempotency_keys_tenant_isolation ON idempotency_keys
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- Explicit, for the reason V45 spells out: V31's default privileges are not present anywhere the
-- schema arrived as a dump with V31 already recorded in flyway_schema_history.
GRANT SELECT, INSERT, UPDATE, DELETE ON idempotency_keys TO agri_app;
