-- File-upload support: an ingest record per uploaded file, and the farm-photo verification snapshot.
--
-- uploaded_media is created at upload time (staging) and flipped to promoted when an entity save
-- adopts it. Its exif_lat/exif_lng are the AUTHORITATIVE location for farm-photo verification —
-- extracted server-side from the original bytes, never taken from the client — so a client cannot
-- claim a photo was taken on the farm when it wasn't.

CREATE TABLE IF NOT EXISTS uploaded_media (
    storage_key   TEXT PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    kind          VARCHAR(32)  NOT NULL,             -- PROFILE_PICTURE | FARM_PHOTO
    content_type  VARCHAR(128) NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    original_name TEXT,
    exif_lat      DOUBLE PRECISION,
    exif_lng      DOUBLE PRECISION,
    taken_at      TIMESTAMP,
    promoted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by    UUID,
    created_at    TIMESTAMP    NOT NULL DEFAULT now()
);

-- Drives the orphan sweep: find un-promoted rows older than the staging TTL.
CREATE INDEX IF NOT EXISTS idx_uploaded_media_gc ON uploaded_media (promoted, created_at);

-- Denormalized farm-photo verification result, computed server-side at farm save from the photo's
-- EXIF GPS vs the mapped boundary. NULL photo_verified = unknown (photo has no GPS), distinct from
-- FALSE (has GPS, but outside the boundary).
ALTER TABLE farms ADD COLUMN IF NOT EXISTS photo_lat      DOUBLE PRECISION;
ALTER TABLE farms ADD COLUMN IF NOT EXISTS photo_lng      DOUBLE PRECISION;
ALTER TABLE farms ADD COLUMN IF NOT EXISTS photo_verified BOOLEAN;
