-- Farm & Farmer normalization (Phase 1, step 1 of the expand/contract migration).
-- Introduces a dedicated `farms` table so a farmer can own many land plots (1:N), instead of the
-- single set of farm columns previously carried on farmer_profiles. The old columns are LEFT IN
-- PLACE here on purpose — they are backfilled from (V15) and only dropped later (V17), after the
-- new read/write paths have been verified in prod. That keeps a rollback window: if anything in the
-- new farm code misbehaves, old code can still read farmer_profiles.
--
-- FK target is farmer_profiles(user_id): that column IS the profile's primary key (there is no
-- separate farmer_profiles.id). `tenant_id` is denormalized onto every farm so the tenant-scoped
-- read model (all list queries filter by tenant_id) works without an extra join back to the profile.

CREATE TABLE IF NOT EXISTS farms (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    farmer_profile_id  UUID NOT NULL REFERENCES farmer_profiles (user_id) ON DELETE CASCADE,
    tenant_id          UUID NOT NULL,
    farm_size          VARCHAR(255),
    latitude           DOUBLE PRECISION,
    longitude          DOUBLE PRECISION,
    location           VARCHAR(255),
    state              VARCHAR(255),
    lga                VARCHAR(255),
    land_tenure        VARCHAR(255),
    farm_photo         TEXT,
    crops              JSONB,
    farm_coordinates   JSONB,
    created_at         TIMESTAMP NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP NOT NULL DEFAULT now()
);

-- Primary access paths: all farms for one farmer (profile/detail views) and tenant-scoped listings.
CREATE INDEX IF NOT EXISTS idx_farms_farmer_profile_id ON farms (farmer_profile_id);
CREATE INDEX IF NOT EXISTS idx_farms_tenant_id ON farms (tenant_id);
