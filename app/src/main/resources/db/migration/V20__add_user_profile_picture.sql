-- Profile pictures move up to the user level so EVERY user type (not just farmers) can have one.
-- Stored as the file-storage key (or a legacy URL). The old per-farmer column is dropped — the
-- user-level column is now the single source of truth for a person's avatar.
ALTER TABLE users ADD COLUMN IF NOT EXISTS profile_picture TEXT;

-- Carry any existing farmer avatars up to the owning user before dropping the old column.
UPDATE users u
SET profile_picture = fp.profile_picture
FROM farmer_profiles fp
WHERE fp.user_id = u.id
  AND fp.profile_picture IS NOT NULL
  AND u.profile_picture IS NULL;

ALTER TABLE farmer_profiles DROP COLUMN IF EXISTS profile_picture;
