-- Remove plaintext passwords from saved registration drafts.
--
-- `registration_drafts.payload` is the registration form's own state, stored verbatim as jsonb and
-- kept for 30 days. The form's state included the password box, so any credential typed before a
-- draft was saved was written into this table in the clear — and into every database dump taken
-- while that draft lived.
--
-- The exposure was bounded: the table is under RLS scoped to the tenant, and every read additionally
-- carries `created_by = <the person who started it>`, so a colleague could not read one. It was still
-- a credential at rest that nothing needed.
--
-- The frontend now strips the password before saving (it writes an empty string), so no NEW draft can
-- carry one. This clears the drafts that already exist rather than waiting up to 30 days for them to
-- expire.

DO $$
DECLARE
    affected int;
BEGIN
    UPDATE registration_drafts
       SET payload = jsonb_set(payload, '{person,password}', '""'::jsonb, false)
     WHERE payload -> 'person' ? 'password'
       AND payload #>> '{person,password}' <> '';

    GET DIAGNOSTICS affected = ROW_COUNT;

    -- Emptied rather than removed, so the shape still matches the form model the draft rehydrates
    -- into. `create_if_missing = false` is what keeps this from ADDING the key to a draft that never
    -- had one — including drafts saved after the frontend fix.
    --
    -- Deliberately does NOT touch `version` or `updated_at`: bumping the version would hand a 409 to
    -- anyone with the composer open mid-edit, and bumping updated_at would silently extend every
    -- draft's 30-day expiry.
    RAISE NOTICE 'V50: cleared a stored password from % registration draft(s).', affected;
END $$;

-- Note for whoever audits this: an UPDATE leaves the previous row version on disk until autovacuum
-- reclaims it, so the old value is not instantly unrecoverable from the raw files. If that matters
-- for your threat model, follow this with `VACUUM FULL registration_drafts` during a maintenance
-- window — it rewrites the table and takes an exclusive lock, which is why it is not done here.
