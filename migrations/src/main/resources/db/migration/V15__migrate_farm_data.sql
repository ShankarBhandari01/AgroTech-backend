-- Farm & Farmer normalization (Phase 1, step 2 of the expand/contract migration).
-- Backfill: create exactly one `farms` row per existing farmer_profiles row, copying its current
-- farm columns over. Every existing farmer thus keeps their single plot as farm #1; additional
-- plots are added later through the new API.
--
-- Idempotent guard: only insert for profiles that don't already have a farm, so re-running this
-- migration (or running it after farms were created some other way) can't duplicate plots. We
-- migrate ALL existing profiles (not just those with non-null farm data) so the 1:1 mapping is
-- total and the frontend's "Farms" tab is never unexpectedly empty for a pre-migration farmer.

INSERT INTO farms (
    farmer_profile_id, tenant_id, farm_size, latitude, longitude, location, state, lga,
    land_tenure, farm_photo, crops, farm_coordinates, created_at, updated_at
)
SELECT
    fp.user_id, fp.tenant_id, fp.farm_size, fp.latitude, fp.longitude, fp.location, fp.state, fp.lga,
    fp.land_tenure, fp.farm_photo, fp.crops, fp.farm_coordinates, fp.created_at, fp.updated_at
FROM farmer_profiles fp
WHERE NOT EXISTS (
    SELECT 1 FROM farms f WHERE f.farmer_profile_id = fp.user_id
);
