-- Settings that belong to the PLATFORM, not to a tenant.
--
-- tenant_settings answers "how does this organisation want to work". This answers "what is switched
-- on for everyone", which no per-tenant row can express: a customer must not be able to disable a
-- fraud control on their own data, and asking every tenant to agree is not a setting, it is a poll.
--
-- One row, enforced. A settings table that can hold two rows is a settings table that eventually
-- does, and then nothing says which one is live — so `singleton` is CHECKed to a fixed value and
-- made the primary key. Reads are `SELECT ... LIMIT 1`; there is nothing else to select.
CREATE TABLE IF NOT EXISTS platform_settings (
    singleton                   BOOLEAN     PRIMARY KEY DEFAULT TRUE,

    -- Whether uploaded photos and documents are fingerprinted and checked for reuse across farmers
    -- (see PhotoAuthenticityUseCase). Default TRUE: every tenant has this today, and a migration
    -- that silently switches off a fraud control is not a migration anyone would consent to.
    photo_authenticity_enabled  BOOLEAN     NOT NULL DEFAULT TRUE,

    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Who last changed it. No FK: the audit value is in the id even after the account is gone, and
    -- users.created_by has already taught us what a missing FK costs when a user is deleted.
    updated_by                  UUID,

    CONSTRAINT platform_settings_singleton CHECK (singleton)
);

-- The row must exist before anything reads it, or the first upload after deploy finds nothing and
-- has to decide what "no settings" means. It means the defaults above, so they are inserted here
-- rather than re-derived in Kotlin.
INSERT INTO platform_settings (singleton) VALUES (TRUE) ON CONFLICT DO NOTHING;

-- Deliberately NO row-level security.
--
-- Every other table is tenant-scoped and RLS keeps organisations apart. This row belongs to no
-- tenant and is read on the upload path for all of them, so an RLS policy keyed on app.tenant_id
-- would match nothing and the check would silently never run — the exact failure mode V52's notes
-- warn about. Write access is gated in the application by Authz.PLATFORM_OWNER, which verifies the
-- caller's tenant TYPE rather than a role name a tenant admin could mint for themselves.
