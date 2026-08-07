-- Self-service organisation sign-up.
--
-- Until now the only public registration was /auth/register, which took its tenant from the
-- X-Tenant header — so anyone signing up publicly landed inside whichever tenant that header named,
-- in practice the platform's own. Organisations now register themselves and wait for the platform
-- owner to approve them, which is what these two states are for.
--
-- ADD VALUE is safe here on Postgres 12+ inside Flyway's transaction because nothing in this
-- migration USES the new values; a value added and used in the same transaction would fail.
ALTER TYPE tenant_status ADD VALUE IF NOT EXISTS 'PENDING';
ALTER TYPE tenant_status ADD VALUE IF NOT EXISTS 'REJECTED';

-- Existing tenants are untouched: the column default stays ACTIVE, so nothing that is live today
-- becomes unreachable. Only rows created by the new signup endpoint start PENDING.
COMMENT ON COLUMN tenants.status IS
    'ACTIVE = usable. PENDING = self-registered, awaiting platform-owner approval (users cannot log in). REJECTED = approval refused. SUSPENDED = disabled after the fact. DELETED = soft-deleted.';
