-- One row per time a farmer was put forward for verification.
--
-- Why a table when farmer_profiles.verification_status already holds the answer: that column is
-- what a farmer IS, and it is overwritten. It cannot say who submitted this farmer, when, how long
-- the queue took, or that a farmer was rejected in March and approved in May after the profile was
-- corrected. The extension worker's "my submissions" screen is exactly those questions, and the
-- status column can answer none of them. This records what HAPPENED; the column stays the truth
-- about the current state, and V52 does not touch it.
--
-- submitted_by is copied from users.created_by at submission time rather than joined on read.
-- created_by is mutable admin data — reassign a farmer to another worker and every past submission
-- would silently change hands, which is the opposite of what a record of a submission is for.

CREATE TABLE IF NOT EXISTS farmer_review_requests (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id        UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    farmer_id        UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,

    -- Nullable: a self-registration or a seed row was submitted by nobody, and nobody is waiting on
    -- its outcome. ON DELETE SET NULL, never CASCADE — deleting a worker must not delete the record
    -- of the farmers they registered.
    submitted_by     UUID        REFERENCES users (id) ON DELETE SET NULL,

    status           TEXT        NOT NULL DEFAULT 'PENDING',
    rejection_reason TEXT,
    reviewed_by      UUID        REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Mirrors FarmerVerificationStatus. The enum and the CHECK must be changed together.
    CONSTRAINT farmer_review_requests_status_check
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),

    -- A decided request states when it was decided, and a pending one does not pretend to have
    -- been. Written as an equivalence rather than two CHECKs so neither half can be added alone.
    -- reviewed_by is deliberately NOT part of it: the backfill below knows the outcome of every
    -- historical decision and the reviewer of none.
    CONSTRAINT farmer_review_requests_decision_check
        CHECK ((status = 'PENDING') = (reviewed_at IS NULL))
);

-- At most one OPEN request per farmer. Partial, so the closed history a farmer accumulates over
-- several rounds of correction is unconstrained while the queue itself cannot contain the same
-- farmer twice. This is also the ON CONFLICT target the insert uses, which makes a
-- double-submitted registration free rather than a duplicate queue entry.
CREATE UNIQUE INDEX IF NOT EXISTS uq_farmer_review_requests_open
    ON farmer_review_requests (farmer_id)
    WHERE status = 'PENDING';

-- The worker's "my submissions" list, newest first.
CREATE INDEX IF NOT EXISTS idx_farmer_review_requests_submitter
    ON farmer_review_requests (submitted_by, created_at DESC);

-- The reviewers' queue, and the lookup the notifier makes after a decision.
CREATE INDEX IF NOT EXISTS idx_farmer_review_requests_farmer
    ON farmer_review_requests (farmer_id, created_at DESC);

-- ---------------------------------------------------------------- backfill

-- Every farmer that already exists gets the request that would have been written had this table
-- existed when they were registered. Without it the workers' screens are empty for months and the
-- pending queue here disagrees with the pending queue in farmer_profiles on day one.
--
-- reviewed_at is updated_at for a decided farmer: the closest thing to a decision timestamp the old
-- shape recorded. reviewed_by stays null — nothing in the old shape knew it, and inventing an
-- admin id would be worse than admitting the gap.
--
-- MUST run before RLS is enabled below. FORCE ROW LEVEL SECURITY applies to the table owner too,
-- and the migration connection carries no app.tenant_id — so an insert after the ALTER would be
-- rejected row by row, leaving an empty table and a green migration.
-- submitted_by is resolved through a LEFT JOIN rather than copied straight from users.created_by,
-- and that is not defensive tidiness — it is load-bearing. created_by carries no foreign key of its
-- own, so it has accumulated ids of users who no longer exist (three of them in the development
-- database, which is how this was found: the straight copy failed the FK on this table and rolled
-- the whole migration back). A creator who cannot be resolved becomes NULL, which is exactly the
-- value ON DELETE SET NULL above would have produced had the deletion gone through this table.
INSERT INTO farmer_review_requests
    (tenant_id, farmer_id, submitted_by, status, rejection_reason, reviewed_at, created_at, updated_at)
SELECT fp.tenant_id,
       fp.user_id,
       creator.id,
       fp.verification_status,
       fp.rejection_reason,
       CASE WHEN fp.verification_status = 'PENDING' THEN NULL ELSE fp.updated_at END,
       fp.created_at,
       fp.updated_at
FROM farmer_profiles fp
INNER JOIN users u ON u.id = fp.user_id
LEFT JOIN users creator ON creator.id = u.created_by
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------- row-level security

-- Same shape as V39's, using V36's helpers. The platform-scope arm is here for the same reason it
-- is there: cross-tenant background work (retention, reporting) would otherwise match no rows and
-- fail silently, which reads exactly like "there was nothing to do".
ALTER TABLE farmer_review_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE farmer_review_requests FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS farmer_review_requests_tenant_isolation ON farmer_review_requests;

CREATE POLICY farmer_review_requests_tenant_isolation ON farmer_review_requests
    USING      (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());
