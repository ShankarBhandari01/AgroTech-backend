-- Reconcile farmers approved BEFORE the approve→active status sync existed: an APPROVED verification
-- with a still-disabled account is contradictory (an approved farmer should be usable). Bring the
-- account status in line — approved ⇒ active. Idempotent: only touches disabled rows, so re-running
-- affects nothing. Going forward this stays consistent via FarmerServiceImpl.updateVerificationStatus.
UPDATE users u
SET status = 'active', updated_at = now()
FROM farmer_profiles fp
WHERE fp.user_id = u.id
  AND fp.verification_status = 'APPROVED'
  AND u.status = 'disabled';
