-- Move region_id from farmer_profiles to farms
-- This aligns the geographic location of operational regions with the physical land plots rather than the farmer's personal profile.

ALTER TABLE farms ADD COLUMN region_id UUID REFERENCES regions(id);

-- Backfill existing farms with the region_id from their parent farmer_profile
UPDATE farms f
SET region_id = fp.region_id
FROM farmer_profiles fp
WHERE f.farmer_profile_id = fp.user_id;

-- We intentionally DO NOT drop fp.region_id yet to preserve a rollback window (expand/contract pattern).
